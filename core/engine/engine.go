// Package engine implements the pure typing-session state machine described in
// docs/ARCHITECTURE.md §5. It performs no I/O and runs as a single-goroutine
// actor so state transitions are race-free and deterministic.
package engine

import (
	"context"
	cryptorand "crypto/rand"
	"log/slog"
	"slices"
	"sync"
	"time"

	"github.com/oklog/ulid/v2"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	inputQueueSize  = 1024
	outputQueueSize = 256
)

// IDFunc generates a session identifier for a session starting at t.
type IDFunc func(t time.Time) string

type msgKind int

const (
	msgTyping msgKind = iota + 1
	msgMessage
	msgDisconnected
	msgSetTiming
	msgTimer
	msgCleanup
	msgSnapshot
)

type actorMsg struct {
	kind   msgKind
	typing model.TypingSignal
	msg    model.MessageSignal
	timing model.Timing
	key    string
	gen    uint64
	at     time.Time
	snapCh chan []model.Session
}

type openEntry struct {
	session model.Session
	timer   Timer
	gen     uint64
}

type closedEntry struct {
	session model.Session
	timer   Timer
	gen     uint64
}

// Engine tracks live typing sessions and detects sent, abandoned, and blip
// outcomes per (ChatID, SenderID) key.
type Engine struct {
	clock  Clock
	timing model.Timing
	newID  IDFunc

	in     chan actorMsg
	events chan model.EngineEvent

	doneOnce sync.Once
	done     chan struct{}

	// Actor-owned state (accessed only inside Run).
	nextGen      uint64
	open         map[string]*openEntry
	recentClosed map[string]*closedEntry
}

// New constructs an Engine. If clock is nil, SystemClock() is used. If newID is
// nil, a monotonic ULID generator is used. If timing is all zeros,
// model.DefaultTiming() is applied.
func New(clock Clock, timing model.Timing, newID IDFunc) *Engine {
	if clock == nil {
		clock = SystemClock()
	}
	if timing == (model.Timing{}) {
		timing = model.DefaultTiming()
	}
	if newID == nil {
		newID = defaultIDFunc()
	}
	return &Engine{
		clock:        clock,
		timing:       timing,
		newID:        newID,
		in:           make(chan actorMsg, inputQueueSize),
		events:       make(chan model.EngineEvent, outputQueueSize),
		done:         make(chan struct{}),
		open:         make(map[string]*openEntry),
		recentClosed: make(map[string]*closedEntry),
	}
}

func defaultIDFunc() IDFunc {
	entropy := ulid.Monotonic(cryptorand.Reader, 0)
	return func(t time.Time) string {
		var ms uint64
		if !t.IsZero() && t.UnixMilli() >= 0 {
			ms = ulid.Timestamp(t)
		}
		id, err := ulid.New(ms, entropy)
		if err != nil {
			id = ulid.MustNew(ms, cryptorand.Reader)
		}
		return id.String()
	}
}

// Run executes the single-goroutine actor loop until ctx is cancelled.
// When ctx ends, open sessions are left untouched (not closed) and Run returns
// ctx.Err().
func (e *Engine) Run(ctx context.Context) error {
	defer func() {
		e.stopAllTimers()
		e.doneOnce.Do(func() { close(e.done) })
	}()

	for {
		select {
		case <-ctx.Done():
			return ctx.Err()
		case m := <-e.in:
			if !e.handle(ctx, m) {
				return ctx.Err()
			}
		}
	}
}

// Typing enqueues a normalized chatstate signal without blocking.
func (e *Engine) Typing(sig model.TypingSignal) {
	e.enqueueNonBlocking(actorMsg{kind: msgTyping, typing: sig})
}

// Message enqueues a normalized content message signal without blocking.
func (e *Engine) Message(sig model.MessageSignal) {
	e.enqueueNonBlocking(actorMsg{kind: msgMessage, msg: sig})
}

// Disconnected enqueues a connection-loss signal that closes all open sessions
// as unknown/disconnect.
func (e *Engine) Disconnected() {
	e.enqueueNonBlocking(actorMsg{kind: msgDisconnected})
}

// SetTiming updates timing thresholds for subsequent transitions and checks.
func (e *Engine) SetTiming(t model.Timing) {
	e.enqueueNonBlocking(actorMsg{kind: msgSetTiming, timing: t})
}

// Events returns the buffered (256) channel of emitted EngineEvents.
func (e *Engine) Events() <-chan model.EngineEvent {
	return e.events
}

// Snapshot returns deep copies of all currently open sessions via the actor.
func (e *Engine) Snapshot() []model.Session {
	reply := make(chan []model.Session, 1)
	select {
	case e.in <- actorMsg{kind: msgSnapshot, snapCh: reply}:
	case <-e.done:
		return nil
	}
	select {
	case snap := <-reply:
		return snap
	case <-e.done:
		return nil
	}
}

func (e *Engine) enqueueNonBlocking(m actorMsg) {
	select {
	case e.in <- m:
	default:
		slog.Warn("engine input queue full, dropping message", "kind", m.kind)
	}
}

func (e *Engine) enqueueTimer(m actorMsg) {
	select {
	case e.in <- m:
	case <-e.done:
	}
}

func (e *Engine) handle(ctx context.Context, m actorMsg) bool {
	switch m.kind {
	case msgTyping:
		return e.handleTyping(ctx, m.typing)
	case msgMessage:
		return e.handleMessage(ctx, m.msg)
	case msgDisconnected:
		return e.handleDisconnected(ctx)
	case msgSetTiming:
		e.timing = m.timing
		return true
	case msgTimer:
		return e.handleTimer(ctx, m.key, m.gen, m.at)
	case msgCleanup:
		e.handleCleanup(m.key, m.gen)
		return true
	case msgSnapshot:
		m.snapCh <- e.snapshotOpen()
		return true
	default:
		return true
	}
}

func (e *Engine) handleTyping(ctx context.Context, sig model.TypingSignal) bool {
	key := sig.Key()
	at := sig.At
	if at.IsZero() {
		at = e.clock.Now()
	}

	switch sig.State {
	case model.StateComposing:
		entry, exists := e.open[key]
		if !exists {
			e.clearRecentClosed(key)
			s := model.Session{
				ID:           e.newID(at),
				ChatID:       sig.ChatID,
				SenderID:     sig.SenderID,
				IsGroup:      sig.IsGroup,
				Media:        normalizeMedia(sig.Media),
				StartedAt:    at,
				LastSignalAt: at,
				Signals:      1,
				State:        model.SessionComposing,
				Reason:       model.ReasonNone,
			}
			entry = &openEntry{session: s}
			e.open[key] = entry
			e.scheduleSessionTimer(key, entry, e.expireAfter())
			return e.emit(ctx, model.EngineEvent{
				Kind:    model.TypingStarted,
				Session: cloneSession(entry.session),
			})
		}

		// COMPOSING -> COMPOSING or PAUSED -> COMPOSING
		entry.session.LastSignalAt = at
		entry.session.Signals++
		entry.session.Media = mergeMedia(entry.session.Media, sig.Media)
		entry.session.State = model.SessionComposing
		entry.session.PausedAt = nil
		e.scheduleSessionTimer(key, entry, e.expireAfter())
		return e.emit(ctx, model.EngineEvent{
			Kind:    model.TypingUpdated,
			Session: cloneSession(entry.session),
		})

	case model.StatePaused:
		entry, exists := e.open[key]
		if !exists || entry.session.State != model.SessionComposing {
			return true
		}
		pausedAt := at
		entry.session.State = model.SessionPaused
		entry.session.PausedAt = &pausedAt
		entry.session.LastSignalAt = at
		e.scheduleSessionTimer(key, entry, e.sendGrace())
		return e.emit(ctx, model.EngineEvent{
			Kind:    model.TypingUpdated,
			Session: cloneSession(entry.session),
		})

	default:
		return true
	}
}

func (e *Engine) handleMessage(ctx context.Context, sig model.MessageSignal) bool {
	key := sig.Key()
	at := sig.At
	if at.IsZero() {
		at = e.clock.Now()
	}

	if entry, exists := e.open[key]; exists {
		e.stopEntryTimer(entry)
		delete(e.open, key)
		e.clearRecentClosed(key)

		endedAt := at
		entry.session.EndedAt = &endedAt
		entry.session.State = model.SessionSent
		entry.session.Reason = model.ReasonNone
		if entry.session.PausedAt != nil {
			entry.session.TypedMs = nonNegativeMs(entry.session.PausedAt.Sub(entry.session.StartedAt))
		} else {
			entry.session.TypedMs = nonNegativeMs(at.Sub(entry.session.StartedAt))
		}

		return e.emit(ctx, model.EngineEvent{
			Kind:    model.SessionEnded,
			Session: cloneSession(entry.session),
		})
	}

	closed, exists := e.recentClosed[key]
	if !exists {
		return true
	}

	window := e.lateMessageWindow()
	if window <= 0 || closed.session.EndedAt == nil || at.Sub(*closed.session.EndedAt) > window {
		e.clearRecentClosed(key)
		return true
	}
	if at.Before(closed.session.StartedAt) {
		return true
	}

	e.clearRecentClosed(key)
	endedAt := at
	closed.session.State = model.SessionSent
	closed.session.Reason = model.ReasonLateMessage
	closed.session.EndedAt = &endedAt

	return e.emit(ctx, model.EngineEvent{
		Kind:    model.SessionCorrected,
		Session: cloneSession(closed.session),
	})
}

func (e *Engine) handleTimer(ctx context.Context, key string, gen uint64, firedAt time.Time) bool {
	entry, exists := e.open[key]
	if !exists || entry.gen != gen {
		return true
	}

	delete(e.open, key)
	entry.timer = nil

	if firedAt.IsZero() {
		firedAt = e.clock.Now()
	}

	ref := entry.session.LastSignalAt
	if entry.session.PausedAt != nil {
		ref = *entry.session.PausedAt
	}
	typedMs := nonNegativeMs(ref.Sub(entry.session.StartedAt))

	endedAt := firedAt
	entry.session.TypedMs = typedMs
	entry.session.EndedAt = &endedAt

	switch entry.session.State {
	case model.SessionPaused:
		entry.session.Reason = model.ReasonPaused
	default:
		entry.session.Reason = model.ReasonTimeout
	}

	if typedMs < e.timing.MinGhostTypingMs && entry.session.Signals == 1 {
		entry.session.State = model.SessionBlip
	} else {
		entry.session.State = model.SessionAbandoned
	}

	e.rememberClosed(key, entry.session)

	return e.emit(ctx, model.EngineEvent{
		Kind:    model.SessionEnded,
		Session: cloneSession(entry.session),
	})
}

func (e *Engine) handleDisconnected(ctx context.Context) bool {
	if len(e.open) == 0 {
		return true
	}

	keys := make([]string, 0, len(e.open))
	for k := range e.open {
		keys = append(keys, k)
	}
	slices.SortFunc(keys, func(a, b string) int {
		sa, sb := e.open[a].session, e.open[b].session
		if sa.StartedAt.Before(sb.StartedAt) {
			return -1
		}
		if sa.StartedAt.After(sb.StartedAt) {
			return 1
		}
		if a < b {
			return -1
		}
		if a > b {
			return 1
		}
		return 0
	})

	now := e.clock.Now()
	for _, key := range keys {
		entry := e.open[key]
		e.stopEntryTimer(entry)
		delete(e.open, key)

		ref := entry.session.LastSignalAt
		if entry.session.PausedAt != nil {
			ref = *entry.session.PausedAt
		}
		endedAt := now
		entry.session.TypedMs = nonNegativeMs(ref.Sub(entry.session.StartedAt))
		entry.session.EndedAt = &endedAt
		entry.session.State = model.SessionUnknown
		entry.session.Reason = model.ReasonDisconnect

		if !e.emit(ctx, model.EngineEvent{
			Kind:    model.SessionEnded,
			Session: cloneSession(entry.session),
		}) {
			return false
		}
	}
	return true
}

func (e *Engine) handleCleanup(key string, gen uint64) {
	closed, exists := e.recentClosed[key]
	if !exists || closed.gen != gen {
		return
	}
	closed.timer = nil
	delete(e.recentClosed, key)
}

func (e *Engine) scheduleSessionTimer(key string, entry *openEntry, d time.Duration) {
	e.stopEntryTimer(entry)
	e.nextGen++
	gen := e.nextGen
	entry.gen = gen
	if d < 0 {
		d = 0
	}
	entry.timer = e.clock.AfterFunc(d, func() {
		e.enqueueTimer(actorMsg{
			kind: msgTimer,
			key:  key,
			gen:  gen,
			at:   e.clock.Now(),
		})
	})
}

func (e *Engine) stopEntryTimer(entry *openEntry) {
	if entry.timer != nil {
		entry.timer.Stop()
		entry.timer = nil
	}
	e.nextGen++
	entry.gen = e.nextGen
}

func (e *Engine) rememberClosed(key string, s model.Session) {
	e.clearRecentClosed(key)
	window := e.lateMessageWindow()
	if window <= 0 {
		return
	}
	e.nextGen++
	gen := e.nextGen
	closed := &closedEntry{
		session: cloneSession(s),
		gen:     gen,
	}
	// Fire cleanup just past the inclusive window boundary so exact-boundary
	// messages remain eligible while anything strictly after the window is freed.
	closed.timer = e.clock.AfterFunc(window+time.Nanosecond, func() {
		e.enqueueTimer(actorMsg{
			kind: msgCleanup,
			key:  key,
			gen:  gen,
		})
	})
	e.recentClosed[key] = closed
}

func (e *Engine) clearRecentClosed(key string) {
	closed, exists := e.recentClosed[key]
	if !exists {
		return
	}
	if closed.timer != nil {
		closed.timer.Stop()
		closed.timer = nil
	}
	delete(e.recentClosed, key)
}

func (e *Engine) stopAllTimers() {
	for _, entry := range e.open {
		if entry.timer != nil {
			entry.timer.Stop()
			entry.timer = nil
		}
	}
	for _, closed := range e.recentClosed {
		if closed.timer != nil {
			closed.timer.Stop()
			closed.timer = nil
		}
	}
}

func (e *Engine) snapshotOpen() []model.Session {
	if len(e.open) == 0 {
		return nil
	}
	out := make([]model.Session, 0, len(e.open))
	for _, entry := range e.open {
		out = append(out, cloneSession(entry.session))
	}
	slices.SortFunc(out, func(a, b model.Session) int {
		if a.StartedAt.Before(b.StartedAt) {
			return -1
		}
		if a.StartedAt.After(b.StartedAt) {
			return 1
		}
		if a.ID < b.ID {
			return -1
		}
		if a.ID > b.ID {
			return 1
		}
		return 0
	})
	return out
}

func (e *Engine) emit(ctx context.Context, ev model.EngineEvent) bool {
	select {
	case e.events <- ev:
		return true
	case <-ctx.Done():
		return false
	}
}

func (e *Engine) expireAfter() time.Duration {
	return time.Duration(max(e.timing.ExpireAfterMs, 0)) * time.Millisecond
}

func (e *Engine) sendGrace() time.Duration {
	return time.Duration(max(e.timing.SendGraceMs, 0)) * time.Millisecond
}

func (e *Engine) lateMessageWindow() time.Duration {
	return time.Duration(max(e.timing.LateMessageWindowMs, 0)) * time.Millisecond
}

func normalizeMedia(media string) string {
	if media == model.MediaAudio {
		return model.MediaAudio
	}
	return model.MediaText
}

func mergeMedia(cur, incoming string) string {
	next := normalizeMedia(incoming)
	if cur == next || cur == model.MediaMixed {
		return cur
	}
	return model.MediaMixed
}

func nonNegativeMs(d time.Duration) int64 {
	if d <= 0 {
		return 0
	}
	return d.Milliseconds()
}

func cloneSession(s model.Session) model.Session {
	if s.PausedAt != nil {
		t := *s.PausedAt
		s.PausedAt = &t
	}
	if s.EndedAt != nil {
		t := *s.EndedAt
		s.EndedAt = &t
	}
	return s
}
