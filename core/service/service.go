// Package service wires together store, wa, engine, rules, notify, and api into
// the runnable Who Writes application service (docs/ARCHITECTURE.md §3, §5–§10).
package service

import (
	"context"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/engine"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/notify"
	"github.com/omerseyfettinozd/who-writes/core/rules"
	"github.com/omerseyfettinozd/who-writes/core/store"
	"github.com/omerseyfettinozd/who-writes/core/wa"
)

const (
	healthDisconnectDelay = 2 * time.Minute
	pruneInterval         = 24 * time.Hour
	subscriberBufSize     = 64
)

// Options configures a Service instance.
type Options struct {
	DataDir  string
	Platform string
	Version  string
	Log      *slog.Logger
	Notifier notify.Notifier // nil -> notify.NewNoop()
	Location *time.Location  // nil -> time.Local
	Clock    engine.Clock    // nil -> engine.SystemClock()
}

// waClient captures the subset of wa.Client methods used by Service so tests can
// inject a deterministic fake implementation.
type waClient interface {
	Start(ctx context.Context) error
	Close() error
	Status() model.Status
	PairQR(ctx context.Context) error
	PairCode(ctx context.Context, phone string) error
	CancelPair()
	Logout(ctx context.Context) error
	Contacts(ctx context.Context) ([]model.Contact, error)
	GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error)
	Reconnect()
}

var (
	_ waClient    = (*wa.Client)(nil)
	_ api.Backend = (*Service)(nil)
)

type liveNotif struct {
	// recorded is the Record decision made once at TypingStarted; a recorded
	// session is always closed in the store even if rules change mid-session.
	recorded bool
	shown    bool
	media    string
}

// Service coordinates WhatsApp signals, typing session detection, rule
// evaluation, persistence, notifications, and API event fan-out.
type Service struct {
	opts  Options
	log   *slog.Logger
	clock engine.Clock

	pushNameMu      sync.Mutex
	pushNamePending bool
	loc             *time.Location
	notifier        notify.Notifier
	store           *store.Store
	wa              waClient
	engine          *engine.Engine
	resolver        *rules.Resolver
	rateLimiter     *rules.RateLimiter

	settingsMu sync.RWMutex
	settings   model.Settings

	namesMu sync.RWMutex
	names   map[string]string

	subMu     sync.RWMutex
	subs      map[uint64]chan api.Event
	nextSubID uint64
	subsDone  bool

	healthMu    sync.Mutex
	healthConn  string
	healthErr   string
	healthTimer engine.Timer

	pruneMu    sync.Mutex
	pruneTimer engine.Timer
	pruneCh    chan struct{}

	// notifState is owned exclusively by the single-goroutine event pump.
	notifState map[string]liveNotif

	runMu  sync.RWMutex
	runCtx context.Context

	closeOnce sync.Once
	closeErr  error
	closed    bool
	closeMu   sync.RWMutex
}

// New initializes a Service backed by <DataDir>/app.db and <DataDir>/whatsmeow.db.
func New(ctx context.Context, o Options) (*Service, error) {
	if o.DataDir == "" {
		return nil, fmt.Errorf("service: dataDir is required")
	}
	if err := os.MkdirAll(o.DataDir, 0o700); err != nil {
		return nil, fmt.Errorf("service: create data dir: %w", err)
	}

	st, err := store.Open(ctx, filepath.Join(o.DataDir, "app.db"))
	if err != nil {
		return nil, fmt.Errorf("service: open store: %w", err)
	}

	srv, err := newWithDeps(ctx, o, st, func(h wa.Handlers) (waClient, error) {
		return wa.New(ctx, wa.Config{
			DataDir:  o.DataDir,
			Platform: o.Platform,
			Version:  o.Version,
			Log:      o.Log,
			LIDs:     st,
			Handlers: h,
		})
	})
	if err != nil {
		_ = st.Close()
		return nil, err
	}
	return srv, nil
}

// newWithDeps constructs a Service with injected store and waClient factory.
func newWithDeps(
	ctx context.Context,
	o Options,
	st *store.Store,
	makeWA func(wa.Handlers) (waClient, error),
) (*Service, error) {
	if st == nil {
		return nil, fmt.Errorf("service: store is required")
	}
	if makeWA == nil {
		return nil, fmt.Errorf("service: wa client factory is required")
	}
	if o.Log == nil {
		o.Log = slog.Default()
	}
	if o.Notifier == nil {
		o.Notifier = notify.NewNoop()
	}
	if o.Location == nil {
		o.Location = time.Local
	}
	if o.Clock == nil {
		o.Clock = engine.SystemClock()
	}

	if closedCount, err := st.CloseDanglingSessions(ctx, o.Clock.Now()); err != nil {
		return nil, fmt.Errorf("service: close dangling sessions: %w", err)
	} else if closedCount > 0 {
		o.Log.Info("closed dangling typing sessions on startup", "count", closedCount)
	}

	settings, err := st.GetSettings(ctx)
	if err != nil {
		return nil, fmt.Errorf("service: load settings: %w", err)
	}
	ruleList, err := st.ListRules(ctx)
	if err != nil {
		return nil, fmt.Errorf("service: load rules: %w", err)
	}

	resolver := rules.NewResolver()
	resolver.SetRules(ruleList)

	s := &Service{
		opts:        o,
		log:         o.Log,
		clock:       o.Clock,
		loc:         o.Location,
		notifier:    o.Notifier,
		store:       st,
		engine:      engine.New(o.Clock, settings.Timing, nil),
		resolver:    resolver,
		rateLimiter: rules.NewRateLimiter(),
		settings:    settings,
		names:       make(map[string]string),
		subs:        make(map[uint64]chan api.Event),
		pruneCh:     make(chan struct{}, 1),
		notifState:  make(map[string]liveNotif),
	}

	if err := s.reloadNames(ctx); err != nil {
		o.Log.Warn("failed to warm contact name cache", "error", err)
	}

	client, err := makeWA(s.waHandlers())
	if err != nil {
		return nil, fmt.Errorf("service: init wa client: %w", err)
	}
	s.wa = client

	return s, nil
}

// Run starts the engine, event pump, daily retention pruner, and WhatsApp
// client, blocking until ctx is cancelled and all loops exit cleanly.
func (s *Service) Run(ctx context.Context) error {
	runCtx, cancel := context.WithCancel(ctx)
	defer cancel()

	s.runMu.Lock()
	s.runCtx = runCtx
	s.runMu.Unlock()

	var wg sync.WaitGroup

	wg.Add(1)
	go func() {
		defer wg.Done()
		_ = s.engine.Run(runCtx)
	}()

	wg.Add(1)
	go func() {
		defer wg.Done()
		s.pumpLoop(runCtx)
	}()

	s.scheduleNextPrune()

	if err := s.wa.Start(runCtx); err != nil && !errors.Is(err, context.Canceled) {
		s.log.Warn("whatsapp start returned error; continuing in degraded mode", "error", err)
	}

	<-runCtx.Done()

	s.stopHealthTimer()
	s.stopPruneTimer()
	cancel()
	wg.Wait()

	return nil
}

// Close releases WhatsApp, notifier, and database resources. Safe to call multiple times.
func (s *Service) Close() error {
	s.closeOnce.Do(func() {
		s.closeMu.Lock()
		s.closed = true
		s.closeMu.Unlock()

		s.stopHealthTimer()
		s.stopPruneTimer()

		var errs []error
		if s.wa != nil {
			if err := s.wa.Close(); err != nil {
				errs = append(errs, fmt.Errorf("close wa: %w", err))
			}
		}
		if s.notifier != nil {
			if err := s.notifier.Close(); err != nil {
				errs = append(errs, fmt.Errorf("close notifier: %w", err))
			}
		}
		if s.store != nil {
			if err := s.store.Close(); err != nil {
				errs = append(errs, fmt.Errorf("close store: %w", err))
			}
		}

		s.subMu.Lock()
		s.subsDone = true
		for id, ch := range s.subs {
			close(ch)
			delete(s.subs, id)
		}
		s.subMu.Unlock()

		s.closeErr = errors.Join(errs...)
	})
	return s.closeErr
}

// Reconnect asks the WhatsApp client to re-establish its connection when paired.
func (s *Service) Reconnect() {
	if s.wa != nil {
		s.wa.Reconnect()
	}
}

// Subscribe registers a new API event listener and returns its receive channel
// together with an unsubscribe function. Slow subscribers drop events rather
// than blocking the service.
func (s *Service) Subscribe() (<-chan api.Event, func()) {
	s.subMu.Lock()
	defer s.subMu.Unlock()

	if s.subsDone {
		ch := make(chan api.Event)
		close(ch)
		return ch, func() {}
	}

	s.nextSubID++
	id := s.nextSubID
	ch := make(chan api.Event, subscriberBufSize)
	s.subs[id] = ch

	var once sync.Once
	unsub := func() {
		once.Do(func() {
			s.subMu.Lock()
			if c, ok := s.subs[id]; ok {
				delete(s.subs, id)
				close(c)
			}
			s.subMu.Unlock()
		})
	}
	return ch, unsub
}

func (s *Service) publish(ev api.Event) {
	s.subMu.RLock()
	defer s.subMu.RUnlock()
	if s.subsDone {
		return
	}
	for _, ch := range s.subs {
		select {
		case ch <- ev:
		default:
			// Slow subscriber: drop without blocking.
		}
	}
}

func (s *Service) isClosed() bool {
	s.closeMu.RLock()
	defer s.closeMu.RUnlock()
	return s.closed
}

func (s *Service) activeContext() context.Context {
	s.runMu.RLock()
	ctx := s.runCtx
	s.runMu.RUnlock()
	if ctx != nil {
		return ctx
	}
	return context.Background()
}

// ---------- WA event handlers ----------

func (s *Service) waHandlers() wa.Handlers {
	return wa.Handlers{
		OnTyping:          s.handleWATyping,
		OnMessage:         s.handleWAMessage,
		OnDisconnected:    s.handleWADisconnected,
		OnStatus:          s.handleWAStatus,
		OnQR:              s.handleWAQR,
		OnPairCode:        s.handleWAPairCode,
		OnPairSuccess:     s.handleWAPairSuccess,
		OnContactsChanged: s.handleWAContactsChanged,
		OnPushName:        s.handleWAPushName,
	}
}

func (s *Service) handleWATyping(sig model.TypingSignal) {
	settings := s.getSettings()
	now := s.clock.Now().In(s.loc)
	dec := s.resolver.Decide(sig.Identity, sig.Media, rules.PhaseTyping, now, settings)
	if dec.Mode == model.ModeOff || !dec.Record {
		return
	}
	s.engine.Typing(sig)
}

func (s *Service) handleWAMessage(sig model.MessageSignal) {
	s.engine.Message(sig)
}

func (s *Service) handleWADisconnected() {
	s.engine.Disconnected()
}

func (s *Service) handleWAStatus(st model.Status) {
	s.updateHealth(st.Conn, st.LastError)
	s.publish(api.Event{
		Method: api.EventStatusChanged,
		Params: st,
	})
}

func (s *Service) handleWAQR(code string) {
	s.publish(api.Event{
		Method: api.EventPairQR,
		Params: api.PairQRParams{Code: code},
	})
}

func (s *Service) handleWAPairCode(code string) {
	s.publish(api.Event{
		Method: api.EventPairCode,
		Params: api.PairCodeParams{Code: code},
	})
}

func (s *Service) handleWAPairSuccess(me model.Me) {
	s.publish(api.Event{
		Method: api.EventPairSuccess,
		Params: api.PairSuccessParams{Me: me},
	})
}

func (s *Service) handleWAContactsChanged() {
	if s.isClosed() {
		return
	}
	ctx, cancel := context.WithTimeout(s.activeContext(), 15*time.Second)
	defer cancel()

	contacts, err := s.wa.Contacts(ctx)
	if err != nil {
		s.log.Warn("failed to fetch contacts from wa", "error", err)
	} else {
		if err := s.store.UpsertContacts(ctx, contacts); err != nil {
			s.log.Warn("failed to persist contacts", "error", err)
		}
		if err := s.reloadNames(ctx); err != nil {
			s.log.Warn("failed to reload contact name cache", "error", err)
		}
	}

	s.publish(api.Event{
		Method: api.EventContactsChanged,
		Params: struct{}{},
	})
}

// handleWAPushName persists a WhatsApp push name (already filtered and
// de-duplicated by the wa client) and refreshes the display-name cache.
func (s *Service) handleWAPushName(jid, pushName string) {
	if s.isClosed() {
		return
	}
	ctx, cancel := context.WithTimeout(s.activeContext(), 5*time.Second)
	defer cancel()
	changed, err := s.store.SetPushName(ctx, jid, pushName)
	if err != nil {
		s.log.Warn("failed to persist push name", "error", err)
		return
	}
	if !changed {
		return
	}
	if c, err := s.store.GetContact(ctx, jid); err == nil {
		s.namesMu.Lock()
		s.names[jid] = contactDisplayName(c)
		s.namesMu.Unlock()
	}
	s.schedulePushNameEvent()
}

// pushNameEventDelay coalesces bursts of push-name updates (history sync can
// deliver hundreds at once) into a single contacts.changed event.
const pushNameEventDelay = 2 * time.Second

func (s *Service) schedulePushNameEvent() {
	s.pushNameMu.Lock()
	defer s.pushNameMu.Unlock()
	if s.pushNamePending {
		return
	}
	s.pushNamePending = true
	s.clock.AfterFunc(pushNameEventDelay, func() {
		s.pushNameMu.Lock()
		s.pushNamePending = false
		s.pushNameMu.Unlock()
		if !s.isClosed() {
			s.publish(api.Event{Method: api.EventContactsChanged, Params: struct{}{}})
		}
	})
}

// ---------- Engine event pump ----------

func (s *Service) pumpLoop(ctx context.Context) {
	events := s.engine.Events()
	for {
		select {
		case <-ctx.Done():
			return
		case ev := <-events:
			s.handleEngineEvent(ctx, ev)
		case <-s.pruneCh:
			s.runPrune(ctx)
			if ctx.Err() == nil {
				s.scheduleNextPrune()
			}
		}
	}
}

func (s *Service) handleEngineEvent(ctx context.Context, ev model.EngineEvent) {
	sess := ev.Session
	settings := s.getSettings()
	now := s.clock.Now().In(s.loc)
	names := s.resolveNames(ctx, sess.ChatID, sess.SenderID, sess.IsGroup)
	names.Loc = s.loc

	switch ev.Kind {
	case model.TypingStarted:
		dec := s.resolver.Decide(sess.Identity(), sess.Media, rules.PhaseTyping, now, settings)
		if !dec.Record {
			return
		}
		s.notifState[sess.ID] = liveNotif{recorded: true, media: sess.Media}
		if dec.NotifyTyping && s.rateLimiter.Allow(sess.SenderID, now, settings.RateLimitPer10Min) {
			n := notify.Format(model.KindTyping, sess, names, settings.Language)
			n.Silent = !settings.Sound
			if err := s.notifier.Show(n); err != nil {
				s.log.Warn("failed to show typing notification", "error", err)
			} else {
				sess.Notified = true
				s.notifState[sess.ID] = liveNotif{recorded: true, shown: true, media: sess.Media}
			}
		}
		if err := s.store.UpsertSession(ctx, sess); err != nil {
			s.log.Warn("failed to upsert started session", "id", sess.ID, "error", err)
			return
		}
		s.publishSession(ctx, sess, names)

	case model.TypingUpdated:
		st, live := s.notifState[sess.ID]
		if !live || !st.recorded {
			return
		}
		if st.shown {
			sess.Notified = true
			if sess.Media != st.media {
				n := notify.Format(model.KindTyping, sess, names, settings.Language)
				n.Silent = !settings.Sound
				if err := s.notifier.Show(n); err != nil {
					s.log.Warn("failed to update typing notification", "error", err)
				} else {
					st.media = sess.Media
					s.notifState[sess.ID] = st
				}
			}
		}
		if err := s.store.UpsertSession(ctx, sess); err != nil {
			s.log.Warn("failed to upsert updated session", "id", sess.ID, "error", err)
			return
		}
		s.publishSession(ctx, sess, names)

	case model.SessionEnded:
		st := s.notifState[sess.ID]
		delete(s.notifState, sess.ID)

		if !st.recorded {
			return
		}
		dec := s.resolver.Decide(sess.Identity(), sess.Media, rules.PhaseGhost, now, settings)

		sess.Notified = st.shown
		switch sess.State {
		case model.SessionAbandoned:
			if dec.Record && dec.NotifyGhost && (st.shown || s.rateLimiter.Allow(sess.SenderID, now, settings.RateLimitPer10Min)) {
				n := notify.Format(model.KindGhost, sess, names, settings.Language)
				n.Silent = !settings.Sound
				if err := s.notifier.Show(n); err != nil {
					s.log.Warn("failed to show ghost notification", "error", err)
				} else {
					sess.Notified = true
				}
			} else {
				if err := s.notifier.Dismiss(sess.Identity().Key()); err != nil {
					s.log.Warn("failed to dismiss notification on abandoned session", "error", err)
				}
			}
		default:
			if err := s.notifier.Dismiss(sess.Identity().Key()); err != nil {
				s.log.Warn("failed to dismiss notification on session end", "state", sess.State, "error", err)
			}
		}

		if err := s.store.UpsertSession(ctx, sess); err != nil {
			s.log.Warn("failed to upsert ended session", "id", sess.ID, "error", err)
			return
		}
		s.publishSession(ctx, sess, names)

	case model.SessionCorrected:
		delete(s.notifState, sess.ID)
		if prev, err := s.store.GetSession(ctx, sess.ID); err == nil {
			sess.Notified = prev.Notified
		}

		dec := s.resolver.Decide(sess.Identity(), sess.Media, rules.PhaseGhost, now, settings)
		if err := s.notifier.Dismiss(sess.Identity().Key()); err != nil {
			s.log.Warn("failed to dismiss notification on session correction", "error", err)
		}
		// A session already stored must stay consistent even if rules changed.
		if _, err := s.store.GetSession(ctx, sess.ID); err != nil && !dec.Record {
			return
		}
		if err := s.store.UpsertSession(ctx, sess); err != nil {
			s.log.Warn("failed to upsert corrected session", "id", sess.ID, "error", err)
			return
		}
		s.publishSession(ctx, sess, names)
	}
}

func (s *Service) publishSession(ctx context.Context, sess model.Session, fallback notify.Names) {
	row, err := s.store.GetSession(ctx, sess.ID)
	if err != nil {
		chatName := fallback.Chat
		if chatName == "" {
			chatName = fallback.Sender
		}
		if chatName == "" {
			chatName = sess.ChatID
		}
		senderName := fallback.Sender
		if senderName == "" {
			senderName = sess.SenderID
		}
		row = store.SessionRow{
			Session:    sess,
			ChatName:   chatName,
			SenderName: senderName,
		}
	}
	s.publish(api.Event{
		Method: api.EventSessionUpsert,
		Params: api.ToSessionDTO(row),
	})
}

// ---------- Health notifications ----------

func (s *Service) updateHealth(conn, lastErr string) {
	var (
		showImmediate bool
		dismiss       bool
	)

	s.healthMu.Lock()
	s.healthConn = conn
	s.healthErr = lastErr
	switch conn {
	case model.ConnConnected:
		if s.healthTimer != nil {
			s.healthTimer.Stop()
			s.healthTimer = nil
		}
		dismiss = true

	case model.ConnLoggedOut:
		if s.healthTimer != nil {
			s.healthTimer.Stop()
			s.healthTimer = nil
		}
		showImmediate = true

	case model.ConnDisconnected, model.ConnConnecting:
		if s.healthTimer == nil {
			s.healthTimer = s.clock.AfterFunc(healthDisconnectDelay, s.onHealthTimeout)
		}

	default:
		// unpaired / pairing: not an unexpected disconnect.
		if s.healthTimer != nil {
			s.healthTimer.Stop()
			s.healthTimer = nil
		}
	}
	s.healthMu.Unlock()

	if dismiss {
		if err := s.notifier.Dismiss(model.HealthKey); err != nil {
			s.log.Warn("failed to dismiss health notification", "error", err)
		}
		return
	}
	if showImmediate {
		settings := s.getSettings()
		n := notify.FormatHealth(model.ConnLoggedOut, settings.Language, "")
		n.Silent = !settings.Sound
		if err := s.notifier.Show(n); err != nil {
			s.log.Warn("failed to show logged_out health notification", "error", err)
		}
	}
}

func (s *Service) onHealthTimeout() {
	if s.isClosed() {
		return
	}
	s.healthMu.Lock()
	conn := s.healthConn
	reason := s.healthErr
	s.healthTimer = nil
	s.healthMu.Unlock()

	if conn != model.ConnDisconnected && conn != model.ConnConnecting {
		return
	}
	settings := s.getSettings()
	n := notify.FormatHealth(conn, settings.Language, healthReason(conn, reason))
	n.Silent = !settings.Sound
	if err := s.notifier.Show(n); err != nil {
		s.log.Warn("failed to show disconnect health notification", "error", err)
	}
}

func (s *Service) stopHealthTimer() {
	s.healthMu.Lock()
	if s.healthTimer != nil {
		s.healthTimer.Stop()
		s.healthTimer = nil
	}
	s.healthMu.Unlock()
}

// ---------- Daily retention pruning ----------

func (s *Service) scheduleNextPrune() {
	s.pruneMu.Lock()
	defer s.pruneMu.Unlock()
	if s.pruneTimer != nil {
		s.pruneTimer.Stop()
	}
	s.pruneTimer = s.clock.AfterFunc(pruneInterval, func() {
		select {
		case s.pruneCh <- struct{}{}:
		default:
		}
	})
}

func (s *Service) stopPruneTimer() {
	s.pruneMu.Lock()
	if s.pruneTimer != nil {
		s.pruneTimer.Stop()
		s.pruneTimer = nil
	}
	s.pruneMu.Unlock()
}

func (s *Service) runPrune(ctx context.Context) {
	settings := s.getSettings()
	if settings.RetentionDays <= 0 {
		return
	}
	cutoff := s.clock.Now().AddDate(0, 0, -settings.RetentionDays)
	deleted, err := s.store.Prune(ctx, cutoff)
	if err != nil {
		s.log.Warn("daily session prune failed", "error", err)
		return
	}
	if deleted > 0 {
		s.log.Info("pruned expired sessions", "deleted", deleted, "retentionDays", settings.RetentionDays)
	}
}

// ---------- Settings & contact name caches ----------

func (s *Service) getSettings() model.Settings {
	s.settingsMu.RLock()
	defer s.settingsMu.RUnlock()
	return s.settings
}

func (s *Service) setSettings(cfg model.Settings) {
	s.settingsMu.Lock()
	s.settings = cfg
	s.settingsMu.Unlock()
}

func (s *Service) reloadNames(ctx context.Context) error {
	contacts, err := s.store.ListContacts(ctx, store.ContactQuery{Kind: "all"})
	if err != nil {
		return fmt.Errorf("service: list contacts for name cache: %w", err)
	}
	next := make(map[string]string, len(contacts))
	for _, c := range contacts {
		next[c.ID] = contactDisplayName(c)
	}
	s.namesMu.Lock()
	s.names = next
	s.namesMu.Unlock()
	return nil
}

func (s *Service) resolveNames(ctx context.Context, chatID, senderID string, isGroup bool) notify.Names {
	sender := s.lookupName(ctx, senderID)
	chat := sender
	if isGroup {
		chat = s.lookupName(ctx, chatID)
	}
	return notify.Names{Sender: sender, Chat: chat}
}

func (s *Service) lookupName(ctx context.Context, id string) string {
	if id == "" {
		return ""
	}
	s.namesMu.RLock()
	name, ok := s.names[id]
	s.namesMu.RUnlock()
	if ok && name != "" {
		return name
	}

	c, err := s.store.GetContact(ctx, id)
	if err == nil {
		resolved := contactDisplayName(c)
		if resolved != "" {
			s.namesMu.Lock()
			s.names[id] = resolved
			s.namesMu.Unlock()
			return resolved
		}
	}
	return model.Describe(id, model.IsGroupID(id), "", "", 0).Title
}

// contactDisplayName is the notification/name-cache title (model.Describe).
func contactDisplayName(c model.Contact) string {
	return model.Describe(c.ID, c.IsGroup, c.Name, c.PushName, c.MemberCount).Title
}

// healthReason returns the failure reason only for disconnects that will not
// auto-reconnect (disconnected with LastError set); otherwise "".
func healthReason(conn, lastErr string) string {
	if conn == model.ConnDisconnected {
		return lastErr
	}
	return ""
}
