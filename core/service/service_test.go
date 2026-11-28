package service

import (
	"context"
	"encoding/csv"
	"encoding/json"
	"io"
	"log/slog"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/engine/clocktest"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
	"github.com/omerseyfettinozd/who-writes/core/wa"
)

// ---------- Test doubles ----------

type fakeWA struct {
	mu           sync.Mutex
	handlers     wa.Handlers
	status       model.Status
	contacts     []model.Contact
	participants map[string][]model.Contact
	started      bool
	closed       bool
	reconnected  int
	pairQRCalls  int
	pairCodeNum  string
	cancelCalls  int
	logoutCalls  int
	pairErr      error
	logoutErr    error
}

func newFakeWA(h wa.Handlers) *fakeWA {
	return &fakeWA{
		handlers: h,
		status: model.Status{
			Conn:     model.ConnConnected,
			Online:   true,
			Platform: "linux",
			Version:  "2.0.0",
		},
		participants: make(map[string][]model.Contact),
	}
}

func (f *fakeWA) Start(_ context.Context) error {
	f.mu.Lock()
	f.started = true
	f.mu.Unlock()
	return nil
}

func (f *fakeWA) Close() error {
	f.mu.Lock()
	f.closed = true
	f.mu.Unlock()
	return nil
}

func (f *fakeWA) Status() model.Status {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.status
}

func (f *fakeWA) setStatus(conn string) {
	f.mu.Lock()
	f.status.Conn = conn
	f.status.Online = conn == model.ConnConnected
	st := f.status
	f.mu.Unlock()
	if f.handlers.OnStatus != nil {
		f.handlers.OnStatus(st)
	}
}

func (f *fakeWA) PairQR(_ context.Context) error {
	f.mu.Lock()
	f.pairQRCalls++
	err := f.pairErr
	f.mu.Unlock()
	return err
}

func (f *fakeWA) PairCode(_ context.Context, phone string) error {
	f.mu.Lock()
	f.pairCodeNum = phone
	err := f.pairErr
	f.mu.Unlock()
	return err
}

func (f *fakeWA) CancelPair() {
	f.mu.Lock()
	f.cancelCalls++
	f.mu.Unlock()
}

func (f *fakeWA) Logout(_ context.Context) error {
	f.mu.Lock()
	f.logoutCalls++
	err := f.logoutErr
	f.mu.Unlock()
	return err
}

func (f *fakeWA) Contacts(_ context.Context) ([]model.Contact, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	out := make([]model.Contact, len(f.contacts))
	copy(out, f.contacts)
	return out, nil
}

func (f *fakeWA) GroupParticipants(_ context.Context, groupID string) ([]model.Contact, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	list := f.participants[groupID]
	out := make([]model.Contact, len(list))
	copy(out, list)
	return out, nil
}

func (f *fakeWA) Reconnect() {
	f.mu.Lock()
	f.reconnected++
	f.mu.Unlock()
}

type recordedNotif struct {
	op    string // "show" | "dismiss"
	notif model.Notification
	key   string
}

type recordingNotifier struct {
	mu     sync.Mutex
	events []recordedNotif
	showCh chan model.Notification
	dismCh chan string
	closed bool
}

func newRecordingNotifier() *recordingNotifier {
	return &recordingNotifier{
		showCh: make(chan model.Notification, 64),
		dismCh: make(chan string, 64),
	}
}

func (r *recordingNotifier) Show(n model.Notification) error {
	r.mu.Lock()
	r.events = append(r.events, recordedNotif{op: "show", notif: n, key: n.Key})
	r.mu.Unlock()
	r.showCh <- n
	return nil
}

func (r *recordingNotifier) Dismiss(key string) error {
	r.mu.Lock()
	r.events = append(r.events, recordedNotif{op: "dismiss", key: key})
	r.mu.Unlock()
	r.dismCh <- key
	return nil
}

func (r *recordingNotifier) Close() error {
	r.mu.Lock()
	r.closed = true
	r.mu.Unlock()
	return nil
}

func (r *recordingNotifier) snapshot() []recordedNotif {
	r.mu.Lock()
	defer r.mu.Unlock()
	out := make([]recordedNotif, len(r.events))
	copy(out, r.events)
	return out
}

func (r *recordingNotifier) countShows() int {
	r.mu.Lock()
	defer r.mu.Unlock()
	n := 0
	for _, e := range r.events {
		if e.op == "show" {
			n++
		}
	}
	return n
}

// ---------- Test harness ----------

type harness struct {
	t        *testing.T
	dir      string
	clk      *clocktest.Fake
	st       *store.Store
	wa       *fakeWA
	notifier *recordingNotifier
	svc      *Service
	evCh     <-chan api.Event
	unsub    func()
	cancel   context.CancelFunc
	runDone  chan error
}

func newHarness(t *testing.T, start time.Time, platform string, preSetup func(*store.Store)) *harness {
	t.Helper()
	ctx := context.Background()
	dir := t.TempDir()
	st, err := store.Open(ctx, filepath.Join(dir, "app.db"))
	if err != nil {
		t.Fatalf("open store: %v", err)
	}
	if preSetup != nil {
		preSetup(st)
	}

	clk := clocktest.NewFake(start)
	notif := newRecordingNotifier()
	var fwa *fakeWA

	svc, err := newWithDeps(ctx, Options{
		DataDir:  dir,
		Platform: platform,
		Version:  "2.0.0-test",
		Log:      slog.New(slog.NewTextHandler(io.Discard, nil)),
		Notifier: notif,
		Location: time.UTC,
		Clock:    clk,
	}, st, func(h wa.Handlers) (waClient, error) {
		fwa = newFakeWA(h)
		return fwa, nil
	})
	if err != nil {
		_ = st.Close()
		t.Fatalf("newWithDeps: %v", err)
	}

	evCh, unsub := svc.Subscribe()
	runCtx, cancel := context.WithCancel(ctx)
	runDone := make(chan error, 1)
	go func() {
		runDone <- svc.Run(runCtx)
	}()

	h := &harness{
		t:        t,
		dir:      dir,
		clk:      clk,
		st:       st,
		wa:       fwa,
		notifier: notif,
		svc:      svc,
		evCh:     evCh,
		unsub:    unsub,
		cancel:   cancel,
		runDone:  runDone,
	}
	t.Cleanup(func() {
		h.unsub()
		h.cancel()
		<-h.runDone
		_ = h.svc.Close()
	})
	return h
}

func (h *harness) waitSessionEvent(wantSender, wantState string) api.SessionDTO {
	h.t.Helper()
	deadline := time.After(3 * time.Second)
	for {
		select {
		case ev := <-h.evCh:
			if ev.Method != api.EventSessionUpsert {
				continue
			}
			dto, ok := ev.Params.(api.SessionDTO)
			if !ok {
				continue
			}
			if (wantSender == "" || dto.SenderID == wantSender) && (wantState == "" || dto.State == wantState) {
				return dto
			}
		case <-deadline:
			h.t.Fatalf("timed out waiting for session.upsert sender=%q state=%q", wantSender, wantState)
		}
	}
}

func (h *harness) waitShow() model.Notification {
	h.t.Helper()
	select {
	case n := <-h.notifier.showCh:
		return n
	case <-time.After(3 * time.Second):
		h.t.Fatalf("timed out waiting for notification Show")
		return model.Notification{}
	}
}

func (h *harness) waitDismiss() string {
	h.t.Helper()
	select {
	case k := <-h.notifier.dismCh:
		return k
	case <-time.After(3 * time.Second):
		h.t.Fatalf("timed out waiting for notification Dismiss")
		return ""
	}
}

// ---------- Scenarios ----------

func TestTypingThenSentShowThenDismiss(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", func(st *store.Store) {
		_ = st.UpsertContacts(context.Background(), []model.Contact{
			{ID: "905551112233@s.whatsapp.net", Name: "Mehmet"},
		})
	})

	id := model.Identity{ChatID: "905551112233@s.whatsapp.net", SenderID: "905551112233@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{
		Identity: id,
		State:    model.StateComposing,
		Media:    model.MediaText,
		At:       h.clk.Now(),
	})

	shown := h.waitShow()
	if shown.Kind != model.KindTyping || shown.Key != id.Key() || !strings.Contains(shown.Title, "Mehmet") {
		t.Fatalf("unexpected typing notification: %+v", shown)
	}
	dto := h.waitSessionEvent(id.SenderID, model.SessionComposing)
	if !dto.Notified || dto.SenderName != "Mehmet" {
		t.Fatalf("unexpected composing dto: %+v", dto)
	}

	h.clk.Advance(3 * time.Second)
	h.wa.handlers.OnMessage(model.MessageSignal{
		Identity:  id,
		MessageID: "msg-1",
		At:        h.clk.Now(),
	})

	dismissed := h.waitDismiss()
	if dismissed != id.Key() {
		t.Fatalf("dismissed key = %q, want %q", dismissed, id.Key())
	}
	ended := h.waitSessionEvent(id.SenderID, model.SessionSent)
	if !ended.Notified || ended.State != model.SessionSent {
		t.Fatalf("unexpected sent dto: %+v", ended)
	}
}

func TestTypingThenAbandonedShowsGhost(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	id := model.Identity{ChatID: "905551110001@s.whatsapp.net", SenderID: "905551110001@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	n1 := h.waitShow()
	if n1.Kind != model.KindTyping {
		t.Fatalf("expected typing notif, got %+v", n1)
	}
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(4 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StatePaused, At: h.clk.Now()})
	h.waitSessionEvent(id.SenderID, model.SessionPaused)

	// SendGrace default is 6s.
	h.clk.Advance(6 * time.Second)
	n2 := h.waitShow()
	if n2.Kind != model.KindGhost || n2.Key != id.Key() {
		t.Fatalf("expected ghost notif, got %+v", n2)
	}
	ended := h.waitSessionEvent(id.SenderID, model.SessionAbandoned)
	if !ended.Notified || ended.State != model.SessionAbandoned {
		t.Fatalf("unexpected abandoned dto: %+v", ended)
	}
}

func TestModeGhostSuppressesTypingShowsGhost(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	id := model.Identity{ChatID: "905551110002@s.whatsapp.net", SenderID: "905551110002@s.whatsapp.net"}
	if _, err := h.svc.RulesSet(context.Background(), model.Rule{
		ContactID: id.SenderID,
		Mode:      model.ModeGhost,
	}); err != nil {
		t.Fatalf("RulesSet: %v", err)
	}

	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	dto := h.waitSessionEvent(id.SenderID, model.SessionComposing)
	if dto.Notified {
		t.Fatalf("expected Notified=false in ghost mode")
	}
	if h.notifier.countShows() != 0 {
		t.Fatalf("expected 0 notifications during typing in ghost mode, got %d", h.notifier.countShows())
	}

	h.clk.Advance(5 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StatePaused, At: h.clk.Now()})
	h.waitSessionEvent(id.SenderID, model.SessionPaused)

	h.clk.Advance(6 * time.Second)
	ghost := h.waitShow()
	if ghost.Kind != model.KindGhost {
		t.Fatalf("expected ghost notification, got %+v", ghost)
	}
	ended := h.waitSessionEvent(id.SenderID, model.SessionAbandoned)
	if !ended.Notified {
		t.Fatalf("expected Notified=true after ghost notification")
	}
}

func TestModeOffSkipsEngineAndStore(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	offID := model.Identity{ChatID: "905551110003@s.whatsapp.net", SenderID: "905551110003@s.whatsapp.net"}
	if _, err := h.svc.RulesSet(context.Background(), model.Rule{
		ContactID: offID.SenderID,
		Mode:      model.ModeOff,
	}); err != nil {
		t.Fatalf("RulesSet: %v", err)
	}

	h.wa.handlers.OnTyping(model.TypingSignal{Identity: offID, State: model.StateComposing, At: h.clk.Now()})

	// Barrier with another contact so any queued engine events would have been processed.
	barrierID := model.Identity{ChatID: "905551110099@s.whatsapp.net", SenderID: "905551110099@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: barrierID, State: model.StateComposing, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(barrierID.SenderID, model.SessionComposing)

	res, err := h.svc.SessionsList(context.Background(), api.SessionsListParams{SenderID: offID.SenderID})
	if err != nil {
		t.Fatalf("SessionsList: %v", err)
	}
	if len(res.Items) != 0 {
		t.Fatalf("expected 0 sessions for mode=off contact, got %d", len(res.Items))
	}
	if got := h.notifier.countShows(); got != 1 {
		t.Fatalf("expected only barrier show (1), got %d", got)
	}
}

func TestQuietHoursAndVIPBypass(t *testing.T) {
	// 02:30 UTC falls inside default 00:00–08:00 quiet hours.
	base := time.Date(2026, 11, 28, 2, 30, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	if _, err := h.svc.SettingsSet(context.Background(), json.RawMessage(`{
		"quietHours": {"enabled": true, "start": "00:00", "end": "08:00", "days": [1,2,3,4,5,6,7]}
	}`)); err != nil {
		t.Fatalf("SettingsSet: %v", err)
	}

	normal := model.Identity{ChatID: "905551110010@s.whatsapp.net", SenderID: "905551110010@s.whatsapp.net"}
	vip := model.Identity{ChatID: "905551110011@s.whatsapp.net", SenderID: "905551110011@s.whatsapp.net"}
	if _, err := h.svc.RulesSet(context.Background(), model.Rule{
		ContactID: vip.SenderID,
		Mode:      model.ModeAll,
		VIP:       true,
	}); err != nil {
		t.Fatalf("RulesSet VIP: %v", err)
	}

	// Normal contact: recorded, no notification.
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: normal, State: model.StateComposing, At: h.clk.Now()})
	dto := h.waitSessionEvent(normal.SenderID, model.SessionComposing)
	if dto.Notified {
		t.Fatalf("expected normal contact suppressed during quiet hours")
	}
	if h.notifier.countShows() != 0 {
		t.Fatalf("expected 0 shows for normal contact during quiet hours")
	}

	// VIP contact: breaks through quiet hours.
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: vip, State: model.StateComposing, At: h.clk.Now()})
	shown := h.waitShow()
	if shown.SenderID != vip.SenderID {
		t.Fatalf("expected VIP show, got %+v", shown)
	}
	h.waitSessionEvent(vip.SenderID, model.SessionComposing)
}

func TestRateLimitAndMediaUpdateDoesNotConsumeQuota(t *testing.T) {
	base := time.Date(2026, 11, 28, 14, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	if _, err := h.svc.SettingsSet(context.Background(), json.RawMessage(`{"rateLimitPer10Min": 2}`)); err != nil {
		t.Fatalf("SettingsSet: %v", err)
	}

	id := model.Identity{ChatID: "905551110020@s.whatsapp.net", SenderID: "905551110020@s.whatsapp.net"}

	// Session 1: text -> audio update (consumes 1 quota, not 2), then sent.
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, Media: model.MediaText, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(1 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, Media: model.MediaAudio, At: h.clk.Now()})
	updated := h.waitShow()
	if updated.Media != model.MediaMixed {
		t.Fatalf("expected updated typing media=mixed, got %+v", updated)
	}
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(1 * time.Second)
	h.wa.handlers.OnMessage(model.MessageSignal{Identity: id, MessageID: "m1", At: h.clk.Now()})
	h.waitDismiss()
	h.waitSessionEvent(id.SenderID, model.SessionSent)

	// Session 2: consumes 2nd (last) quota.
	h.clk.Advance(5 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(1 * time.Second)
	h.wa.handlers.OnMessage(model.MessageSignal{Identity: id, MessageID: "m2", At: h.clk.Now()})
	h.waitDismiss()
	h.waitSessionEvent(id.SenderID, model.SessionSent)

	// Session 3 within 10 min: rate-limited (no Show, still persisted).
	h.clk.Advance(5 * time.Second)
	showsBefore := h.notifier.countShows()
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	dto3 := h.waitSessionEvent(id.SenderID, model.SessionComposing)
	if dto3.Notified {
		t.Fatalf("expected session 3 to be rate limited (notified=false)")
	}
	if h.notifier.countShows() != showsBefore {
		t.Fatalf("expected no new Show when rate limited, got %d -> %d", showsBefore, h.notifier.countShows())
	}
}

func TestLateMessageCorrectionDismissesGhost(t *testing.T) {
	base := time.Date(2026, 11, 28, 15, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	id := model.Identity{ChatID: "905551110030@s.whatsapp.net", SenderID: "905551110030@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(3 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StatePaused, At: h.clk.Now()})
	h.waitSessionEvent(id.SenderID, model.SessionPaused)

	h.clk.Advance(6 * time.Second)
	ghost := h.waitShow()
	if ghost.Kind != model.KindGhost {
		t.Fatalf("expected ghost notification, got %+v", ghost)
	}
	abandoned := h.waitSessionEvent(id.SenderID, model.SessionAbandoned)

	// Message arrives 5s later (within 20s LateMessageWindow).
	h.clk.Advance(5 * time.Second)
	h.wa.handlers.OnMessage(model.MessageSignal{Identity: id, MessageID: "late-1", At: h.clk.Now()})

	dismissed := h.waitDismiss()
	if dismissed != id.Key() {
		t.Fatalf("expected dismiss %q, got %q", id.Key(), dismissed)
	}
	corrected := h.waitSessionEvent(id.SenderID, model.SessionSent)
	if corrected.ID != abandoned.ID || corrected.Reason != model.ReasonLateMessage {
		t.Fatalf("unexpected corrected session: %+v", corrected)
	}
}

func TestHealthDisconnectOverTwoMinutesAndLoggedOut(t *testing.T) {
	base := time.Date(2026, 11, 28, 16, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	// Disconnected < 2 min -> no health notification yet.
	h.wa.setStatus(model.ConnDisconnected)
	h.clk.Advance(119 * time.Second)
	if h.notifier.countShows() != 0 {
		t.Fatalf("expected no health notification before 2 minutes")
	}

	// Crossing 2 min -> health notification shown.
	h.clk.Advance(1 * time.Second)
	n := h.waitShow()
	if n.Key != model.HealthKey || n.Kind != model.KindHealth {
		t.Fatalf("unexpected health notification: %+v", n)
	}

	// Reconnected -> health notification dismissed.
	h.wa.setStatus(model.ConnConnected)
	if k := h.waitDismiss(); k != model.HealthKey {
		t.Fatalf("expected dismiss %q, got %q", model.HealthKey, k)
	}

	// Logged out -> immediate health notification without waiting 2 min.
	h.wa.setStatus(model.ConnLoggedOut)
	lo := h.waitShow()
	if lo.Key != model.HealthKey || lo.Kind != model.KindHealth {
		t.Fatalf("unexpected logged_out health notification: %+v", lo)
	}
}

func TestStartupDanglingCloseContactsSyncPruneAndExport(t *testing.T) {
	base := time.Date(2026, 11, 28, 17, 0, 0, 0, time.UTC)
	oldTime := base.AddDate(0, 0, -200)

	h := newHarness(t, base, "linux", func(st *store.Store) {
		ctx := context.Background()
		// Dangling open session from previous run.
		_ = st.UpsertSession(ctx, model.Session{
			ID:           "dangling-1",
			ChatID:       "905551110040@s.whatsapp.net",
			SenderID:     "905551110040@s.whatsapp.net",
			StartedAt:    base.Add(-1 * time.Hour),
			LastSignalAt: base.Add(-1 * time.Hour),
			Signals:      1,
			State:        model.SessionComposing,
		})
		// Expired session older than default 180-day retention.
		ended := oldTime.Add(5 * time.Second)
		_ = st.UpsertSession(ctx, model.Session{
			ID:           "expired-1",
			ChatID:       "905551110040@s.whatsapp.net",
			SenderID:     "905551110040@s.whatsapp.net",
			StartedAt:    oldTime,
			LastSignalAt: oldTime,
			EndedAt:      &ended,
			Signals:      2,
			TypedMs:      5000,
			State:        model.SessionSent,
		})
	})

	ctx := context.Background()
	// 1. Dangling session was closed on startup.
	dangling, err := h.st.GetSession(ctx, "dangling-1")
	if err != nil {
		t.Fatalf("GetSession dangling: %v", err)
	}
	if dangling.State != model.SessionUnknown || dangling.Reason != model.ReasonDisconnect {
		t.Fatalf("expected dangling session closed as unknown/disconnect, got %+v", dangling)
	}

	// 2. ContactsChanged syncs contacts and refreshes name cache.
	h.wa.mu.Lock()
	h.wa.contacts = []model.Contact{
		{ID: "905551110040@s.whatsapp.net", Name: "Zeynep", Phone: "905551110040"},
	}
	h.wa.mu.Unlock()
	h.wa.handlers.OnContactsChanged()

	deadline := time.After(3 * time.Second)
	for {
		select {
		case ev := <-h.evCh:
			if ev.Method == api.EventContactsChanged {
				goto contactsSynced
			}
		case <-deadline:
			t.Fatalf("timed out waiting for contacts.changed")
		}
	}
contactsSynced:
	contacts, err := h.svc.ContactsList(ctx, api.ContactsListParams{Query: "zeynep"})
	if err != nil || len(contacts) != 1 || contacts[0].Name != "Zeynep" {
		t.Fatalf("unexpected synced contacts: %+v (err=%v)", contacts, err)
	}

	// 3. Desktop data.export writes json and csv files under <dataDir>/exports/.
	jsonExp, err := h.svc.DataExport(ctx, "json")
	if err != nil || jsonExp.Path == "" || !strings.HasPrefix(jsonExp.Path, filepath.Join(h.dir, "exports")) {
		t.Fatalf("unexpected json export: %+v (err=%v)", jsonExp, err)
	}
	rawJSON, err := os.ReadFile(jsonExp.Path)
	if err != nil {
		t.Fatalf("read exported json: %v", err)
	}
	var exported exportPayload
	if err := json.Unmarshal(rawJSON, &exported); err != nil || len(exported.Sessions) != 2 {
		t.Fatalf("unexpected json export content: %s (err=%v)", rawJSON, err)
	}

	csvExp, err := h.svc.DataExport(ctx, "csv")
	if err != nil || csvExp.Path == "" {
		t.Fatalf("unexpected csv export: %+v (err=%v)", csvExp, err)
	}
	rawCSV, err := os.ReadFile(csvExp.Path)
	if err != nil {
		t.Fatalf("read exported csv: %v", err)
	}
	records, err := csv.NewReader(strings.NewReader(string(rawCSV))).ReadAll()
	if err != nil || len(records) != 3 { // header + 2 sessions
		t.Fatalf("unexpected csv export rows=%d err=%v", len(records), err)
	}

	// 4. NotifyTest dispatches a formatted notification.
	if err := h.svc.NotifyTest(ctx, model.KindGhost); err != nil {
		t.Fatalf("NotifyTest: %v", err)
	}
	testNotif := h.waitShow()
	if testNotif.Kind != model.KindGhost {
		t.Fatalf("expected test ghost notification, got %+v", testNotif)
	}

	// 5. Daily prune removes the 200-day-old session after advancing 24h.
	h.clk.Advance(24 * time.Hour)
	// Barrier via a live typing event so the pump has processed pruneCh.
	bID := model.Identity{ChatID: "905551110040@s.whatsapp.net", SenderID: "905551110040@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: bID, State: model.StateComposing, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(bID.SenderID, model.SessionComposing)

	if _, err := h.st.GetSession(ctx, "expired-1"); err != store.ErrNotFound {
		t.Fatalf("expected expired-1 to be pruned, got err=%v", err)
	}
}

func TestAndroidDataExportReturnsContent(t *testing.T) {
	base := time.Date(2026, 11, 28, 18, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "android", nil)

	res, err := h.svc.DataExport(context.Background(), "csv")
	if err != nil {
		t.Fatalf("DataExport android: %v", err)
	}
	if res.Path != "" || !strings.HasPrefix(res.Content, "id,chatId,senderId,") {
		t.Fatalf("expected inline csv content on android, got %+v", res)
	}
}

func TestSlowSubscriberDoesNotBlock(t *testing.T) {
	base := time.Date(2026, 11, 28, 18, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	slowCh, slowUnsub := h.svc.Subscribe()
	defer slowUnsub()
	fastCh, fastUnsub := h.svc.Subscribe()
	defer fastUnsub()

	const total = subscriberBufSize + 20
	for i := 0; i < total; i++ {
		h.wa.handlers.OnQR("qr-code")
	}

	// Fast subscriber receives without blocking even though slowCh never drains.
	received := 0
	for received < subscriberBufSize {
		select {
		case <-fastCh:
			received++
		case <-time.After(2 * time.Second):
			t.Fatalf("fast subscriber stalled at %d", received)
		}
	}
	if len(slowCh) != subscriberBufSize {
		t.Fatalf("expected slow subscriber buffer full (%d), got %d", subscriberBufSize, len(slowCh))
	}
}

func TestModeChangedMidSessionStillClosesRecordedSession(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	id := model.Identity{ChatID: "905551110050@s.whatsapp.net", SenderID: "905551110050@s.whatsapp.net"}
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StateComposing, At: h.clk.Now()})
	h.waitShow()
	h.waitSessionEvent(id.SenderID, model.SessionComposing)

	h.clk.Advance(4 * time.Second)
	h.wa.handlers.OnTyping(model.TypingSignal{Identity: id, State: model.StatePaused, At: h.clk.Now()})
	h.waitSessionEvent(id.SenderID, model.SessionPaused)

	if _, err := h.svc.RulesSet(context.Background(), model.Rule{ContactID: id.SenderID, Mode: model.ModeOff}); err != nil {
		t.Fatalf("RulesSet: %v", err)
	}

	h.clk.Advance(6 * time.Second)
	ended := h.waitSessionEvent(id.SenderID, model.SessionAbandoned)
	if ended.EndedAt == nil {
		t.Fatalf("session must be closed in the store: %+v", ended)
	}
	res, err := h.svc.SessionsList(context.Background(), api.SessionsListParams{Filter: "live"})
	if err != nil || len(res.Items) != 0 {
		t.Fatalf("no live rows expected, got %d err=%v", len(res.Items), err)
	}
}

func TestHealthTextForNonReconnectingDisconnect(t *testing.T) {
	base := time.Date(2026, 11, 28, 16, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)

	h.wa.mu.Lock()
	h.wa.status.LastError = "stream replaced"
	h.wa.mu.Unlock()
	h.wa.setStatus(model.ConnDisconnected)
	h.clk.Advance(2 * time.Minute)
	n := h.waitShow()
	if n.Kind != model.KindHealth || !strings.Contains(n.Body, "stream replaced") || !strings.Contains(n.Body, "Uygulamadan") {
		t.Fatalf("unexpected health body: %+v", n)
	}
}

func TestCSVInjectionIsNeutralized(t *testing.T) {
	data, err := encodeSessionsCSV([]api.SessionDTO{{ID: "1", ChatName: "=HYPERLINK(\"x\")", SenderName: "+1", Reason: "@a", Media: "-1", State: "\tx"}})
	if err != nil {
		t.Fatal(err)
	}
	out := string(data)
	for _, bad := range []string{",=HYPERLINK", ",+1", ",@a", ",-1,", ",\tx"} {
		if strings.Contains(out, bad) {
			t.Errorf("unsafe cell %q in %q", bad, out)
		}
	}
	for _, want := range []string{"'=HYPERLINK", "'+1", "'@a", "'-1", "'\tx"} {
		if !strings.Contains(out, want) {
			t.Errorf("missing %q in %q", want, out)
		}
	}
}

func TestStatsOverviewSinceMsAndSessionsTiePaging(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "linux", nil)
	ctx := context.Background()
	mk := func(id string, at time.Time, state string) model.Session {
		return model.Session{ID: id, ChatID: "c@s.whatsapp.net", SenderID: "c@s.whatsapp.net",
			Media: model.MediaText, State: state, StartedAt: at, LastSignalAt: at}
	}
	for _, s := range []model.Session{
		mk("t1", base.Add(-time.Hour), model.SessionSent),
		mk("t2", base.Add(-time.Hour), model.SessionSent),
		mk("t3", base.Add(-time.Hour), model.SessionAbandoned),
		mk("old", base.Add(-30*time.Hour), model.SessionSent),
	} {
		if err := h.st.UpsertSession(ctx, s); err != nil {
			t.Fatal(err)
		}
	}

	since := base.Add(-2 * time.Hour).UnixMilli()
	ov, err := h.svc.StatsOverview(ctx, &since)
	if err != nil {
		t.Fatal(err)
	}
	if ov.Week.Total != 3 {
		t.Fatalf("week total with sinceMs = %d, want 3", ov.Week.Total)
	}
	ov, err = h.svc.StatsOverview(ctx, nil)
	if err != nil || ov.Week.Total != 4 {
		t.Fatalf("week total without sinceMs = %d err=%v, want 4", ov.Week.Total, err)
	}

	var seen []string
	p := api.SessionsListParams{Limit: 2}
	for i := 0; i < 5; i++ {
		res, err := h.svc.SessionsList(ctx, p)
		if err != nil {
			t.Fatal(err)
		}
		for _, it := range res.Items {
			seen = append(seen, it.ID)
		}
		if res.NextBefore == nil {
			break
		}
		if res.NextBeforeID == nil {
			t.Fatal("nextBeforeId missing")
		}
		p.Before, p.BeforeID = res.NextBefore, *res.NextBeforeID
	}
	if strings.Join(seen, ",") != "t3,t2,t1,old" {
		t.Fatalf("paged ids = %v", seen)
	}
}
