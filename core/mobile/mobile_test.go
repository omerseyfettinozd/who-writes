package wwmobile

import (
	"context"
	"encoding/json"
	"errors"
	"strings"
	"sync"
	"sync/atomic"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/notify"
	"github.com/omerseyfettinozd/who-writes/core/service"
)

type chanSink struct {
	ch       chan string
	onCall   func(string)
	mu       sync.Mutex
	received []string
}

func newChanSink(buf int) *chanSink {
	return &chanSink{ch: make(chan string, buf)}
}

func (s *chanSink) OnEvent(payload string) {
	if s.onCall != nil {
		s.onCall(payload)
	}
	s.mu.Lock()
	s.received = append(s.received, payload)
	s.mu.Unlock()
	select {
	case s.ch <- payload:
	default:
	}
}

func (s *chanSink) waitForMethod(t *testing.T, method string, timeout time.Duration) map[string]any {
	t.Helper()
	timer := time.NewTimer(timeout)
	defer timer.Stop()
	for {
		select {
		case raw := <-s.ch:
			var env map[string]any
			if err := json.Unmarshal([]byte(raw), &env); err != nil {
				t.Fatalf("event is not valid JSON: %v (raw=%q)", err, raw)
			}
			if env["method"] == method {
				return env
			}
		case <-timer.C:
			t.Fatalf("timed out waiting for event %q", method)
		}
	}
}

type logEntry struct {
	level string
	msg   string
}

type testLogger struct {
	mu      sync.Mutex
	entries []logEntry
	panicOn bool
}

func (l *testLogger) Log(level string, msg string) {
	if l.panicOn {
		panic("logger boom")
	}
	l.mu.Lock()
	l.entries = append(l.entries, logEntry{level: level, msg: msg})
	l.mu.Unlock()
}

func (l *testLogger) snapshot() []logEntry {
	l.mu.Lock()
	defer l.mu.Unlock()
	cp := make([]logEntry, len(l.entries))
	copy(cp, l.entries)
	return cp
}

type fakeService struct {
	opts           service.Options
	eventsCh       chan api.Event
	reconnectCount atomic.Int32
	closed         atomic.Bool
	runStarted     chan struct{}
	statusFn       func(ctx context.Context) (model.Status, error)
	runFn          func(ctx context.Context) error
	unsubOnce      sync.Once
}

func newFakeService(opts service.Options) *fakeService {
	return &fakeService{
		opts:       opts,
		eventsCh:   make(chan api.Event, 32),
		runStarted: make(chan struct{}),
	}
}

func (f *fakeService) Run(ctx context.Context) error {
	close(f.runStarted)
	if f.runFn != nil {
		return f.runFn(ctx)
	}
	<-ctx.Done()
	return nil
}

func (f *fakeService) Close() error {
	f.closed.Store(true)
	return nil
}

func (f *fakeService) Subscribe() (<-chan api.Event, func()) {
	return f.eventsCh, func() {
		f.unsubOnce.Do(func() {
			close(f.eventsCh)
		})
	}
}

func (f *fakeService) Reconnect() {
	f.reconnectCount.Add(1)
}

func (f *fakeService) Status(ctx context.Context) (model.Status, error) {
	if f.statusFn != nil {
		return f.statusFn(ctx)
	}
	return model.Status{
		Conn:     model.ConnUnpaired,
		Platform: f.opts.Platform,
		Version:  f.opts.Version,
	}, nil
}

func (f *fakeService) PairStart(context.Context, string, string) error { return nil }
func (f *fakeService) PairCancel(context.Context) error                { return nil }
func (f *fakeService) AccountLogout(context.Context) error             { return nil }
func (f *fakeService) SessionsList(context.Context, api.SessionsListParams) (api.SessionsListResult, error) {
	return api.SessionsListResult{}, nil
}
func (f *fakeService) SessionsDelete(context.Context, []string, bool) (int, error) { return 0, nil }
func (f *fakeService) StatsOverview(context.Context, *int64) (api.OverviewDTO, error) {
	return api.OverviewDTO{}, nil
}
func (f *fakeService) StatsContact(context.Context, string) (api.ContactStatsDTO, error) {
	return api.ContactStatsDTO{}, nil
}
func (f *fakeService) ContactsList(context.Context, api.ContactsListParams) ([]model.Contact, error) {
	return nil, nil
}
func (f *fakeService) ChatsList(context.Context, api.ChatsListParams) (api.ChatsListResult, error) {
	return api.ChatsListResult{}, nil
}

func (f *fakeService) ChatsGet(context.Context, string) (api.ChatSummary, error) {
	return api.ChatSummary{}, nil
}

func (f *fakeService) GroupsPulse(context.Context, string) (api.GroupPulse, error) {
	return api.GroupPulse{}, nil
}

func (f *fakeService) GroupParticipants(context.Context, string) ([]model.Contact, error) {
	return nil, nil
}
func (f *fakeService) RulesList(context.Context) ([]model.Rule, error) { return nil, nil }
func (f *fakeService) RulesSet(context.Context, model.Rule) (model.Rule, error) {
	return model.Rule{}, nil
}
func (f *fakeService) RulesDelete(context.Context, string) error { return nil }
func (f *fakeService) SettingsGet(context.Context) (model.Settings, error) {
	return model.DefaultSettings(), nil
}
func (f *fakeService) SettingsSet(context.Context, json.RawMessage) (model.Settings, error) {
	return model.DefaultSettings(), nil
}
func (f *fakeService) NotifyTest(_ context.Context, kind string) error {
	if f.opts.Notifier == nil {
		return nil
	}
	return f.opts.Notifier.Show(model.Notification{
		Key:   "test|test",
		Kind:  kind,
		Title: "Test",
		Body:  "Body",
	})
}
func (f *fakeService) DataExport(context.Context, string) (api.DataExportResult, error) {
	return api.DataExportResult{}, nil
}

func TestCallBeforeStartReturnsErrorEnvelope(t *testing.T) {
	b := newBridge(nil)

	cases := []struct {
		name     string
		req      string
		wantID   any
		wantCode float64
	}{
		{
			name:     "numeric id status.get",
			req:      `{"jsonrpc":"2.0","id":1,"method":"status.get"}`,
			wantID:   float64(1),
			wantCode: float64(api.CodeInternalError),
		},
		{
			name:     "string id status.get",
			req:      `{"jsonrpc":"2.0","id":"req-42","method":"status.get"}`,
			wantID:   "req-42",
			wantCode: float64(api.CodeInternalError),
		},
		{
			name:     "invalid json",
			req:      `not-json`,
			wantID:   nil,
			wantCode: float64(api.CodeInternalError),
		},
	}

	for _, tc := range cases {
		t.Run(tc.name, func(t *testing.T) {
			resp := b.call(tc.req)
			var env map[string]any
			if err := json.Unmarshal([]byte(resp), &env); err != nil {
				t.Fatalf("Call returned invalid JSON: %v (resp=%q)", err, resp)
			}
			if env["jsonrpc"] != "2.0" {
				t.Fatalf("jsonrpc = %v, want 2.0", env["jsonrpc"])
			}
			if env["id"] != tc.wantID {
				t.Fatalf("id = %#v, want %#v", env["id"], tc.wantID)
			}
			if _, hasResult := env["result"]; hasResult {
				t.Fatalf("unexpected result field in error envelope: %s", resp)
			}
			errObj, ok := env["error"].(map[string]any)
			if !ok {
				t.Fatalf("missing error object: %s", resp)
			}
			if errObj["code"] != tc.wantCode {
				t.Fatalf("error.code = %v, want %v", errObj["code"], tc.wantCode)
			}
			msg, _ := errObj["message"].(string)
			if msg == "" {
				t.Fatalf("error.message should be non-empty: %s", resp)
			}
		})
	}
}

func TestStartStopLifecycleWithRealService(t *testing.T) {
	b := newBridge(defaultServiceFactory)
	sink := newChanSink(32)
	logger := &testLogger{}
	b.setLogger(logger)
	b.setTimeZone("Europe/Istanbul")

	if b.isRunning() {
		t.Fatal("expected bridge to be stopped initially")
	}

	dataDir := t.TempDir()
	if err := b.start(dataDir, sink, "2.0.0-test"); err != nil {
		t.Fatalf("start failed: %v", err)
	}
	t.Cleanup(b.stop)

	if !b.isRunning() {
		t.Fatal("expected bridge to be running after start")
	}

	// Second Start is a no-op.
	if err := b.start(dataDir, sink, "2.0.0-ignored"); err != nil {
		t.Fatalf("second start should be no-op, got error: %v", err)
	}

	// Call status.get and verify android platform and version.
	resp := b.call(`{"jsonrpc":"2.0","id":7,"method":"status.get"}`)
	var statusResp struct {
		JSONRPC string        `json:"jsonrpc"`
		ID      int           `json:"id"`
		Result  model.Status  `json:"result"`
		Error   *api.RPCError `json:"error"`
	}
	if err := json.Unmarshal([]byte(resp), &statusResp); err != nil {
		t.Fatalf("unmarshal status.get response: %v (raw=%q)", err, resp)
	}
	if statusResp.Error != nil {
		t.Fatalf("unexpected rpc error: %+v", statusResp.Error)
	}
	if statusResp.JSONRPC != "2.0" || statusResp.ID != 7 {
		t.Fatalf("unexpected envelope header: %+v", statusResp)
	}
	if statusResp.Result.Platform != "android" {
		t.Fatalf("platform = %q, want android", statusResp.Result.Platform)
	}
	if statusResp.Result.Version != "2.0.0-test" {
		t.Fatalf("version = %q, want 2.0.0-test", statusResp.Result.Version)
	}
	if statusResp.Result.Conn != model.ConnUnpaired {
		t.Fatalf("conn = %q, want unpaired", statusResp.Result.Conn)
	}

	// Trigger notify.test and confirm notify.show envelope arrives on EventSink.
	notifyResp := b.call(`{"jsonrpc":"2.0","id":8,"method":"notify.test","params":{"kind":"typing"}}`)
	if !strings.Contains(notifyResp, `"ok":true`) {
		t.Fatalf("unexpected notify.test response: %s", notifyResp)
	}

	ev := sink.waitForMethod(t, api.EventNotifyShow, 2*time.Second)
	if ev["jsonrpc"] != "2.0" {
		t.Fatalf("notify.show jsonrpc = %v, want 2.0", ev["jsonrpc"])
	}
	if _, hasID := ev["id"]; hasID {
		t.Fatalf("notification envelope must not include id: %+v", ev)
	}
	params, ok := ev["params"].(map[string]any)
	if !ok {
		t.Fatalf("notify.show params not an object: %+v", ev)
	}
	if params["kind"] != model.KindTyping {
		t.Fatalf("notify.show params.kind = %v, want typing", params["kind"])
	}

	// Stop cleanly and verify idempotent stop + post-stop error envelope.
	b.stop()
	if b.isRunning() {
		t.Fatal("expected bridge to be stopped after stop")
	}
	b.stop() // second stop is no-op

	afterStop := b.call(`{"jsonrpc":"2.0","id":9,"method":"status.get"}`)
	if !strings.Contains(afterStop, `"error"`) {
		t.Fatalf("expected error envelope after stop, got: %s", afterStop)
	}

	if len(logger.snapshot()) == 0 {
		t.Fatal("expected logger to receive lifecycle log entries")
	}
}

func TestEventEnvelopesFromSubscribeAndNotifier(t *testing.T) {
	var created *fakeService
	b := newBridge(func(_ context.Context, opts service.Options) (bridgeService, error) {
		created = newFakeService(opts)
		return created, nil
	})
	sink := newChanSink(16)

	if err := b.start(t.TempDir(), sink, "2.0.0"); err != nil {
		t.Fatalf("start: %v", err)
	}
	t.Cleanup(b.stop)
	<-created.runStarted

	// 1) Service subscription event (pair.code)
	created.eventsCh <- api.Event{
		Method: api.EventPairCode,
		Params: api.PairCodeParams{Code: "ABCD-EFGH"},
	}
	pairEnv := sink.waitForMethod(t, api.EventPairCode, 2*time.Second)
	if pairEnv["jsonrpc"] != "2.0" {
		t.Fatalf("pair.code jsonrpc = %v, want 2.0", pairEnv["jsonrpc"])
	}
	if _, hasID := pairEnv["id"]; hasID {
		t.Fatalf("pair.code notification must not have id")
	}
	pairParams := pairEnv["params"].(map[string]any)
	if pairParams["code"] != "ABCD-EFGH" {
		t.Fatalf("pair.code params.code = %v, want ABCD-EFGH", pairParams["code"])
	}

	// 2) Notifier Show -> notify.show
	if err := created.opts.Notifier.Show(model.Notification{
		Key:      "chat|sender",
		Kind:     model.KindGhost,
		Title:    "Title",
		Body:     "Body",
		ChatID:   "chat",
		SenderID: "sender",
		Silent:   true,
	}); err != nil {
		t.Fatalf("notifier.Show: %v", err)
	}
	showEnv := sink.waitForMethod(t, notify.MethodShow, 2*time.Second)
	if showEnv["jsonrpc"] != "2.0" {
		t.Fatalf("notify.show jsonrpc = %v, want 2.0", showEnv["jsonrpc"])
	}
	if _, hasID := showEnv["id"]; hasID {
		t.Fatalf("notify.show notification must not have id")
	}
	showParams := showEnv["params"].(map[string]any)
	if showParams["key"] != "chat|sender" || showParams["kind"] != model.KindGhost || showParams["silent"] != true {
		t.Fatalf("unexpected notify.show params: %+v", showParams)
	}

	// 3) Notifier Dismiss -> notify.dismiss
	if err := created.opts.Notifier.Dismiss("chat|sender"); err != nil {
		t.Fatalf("notifier.Dismiss: %v", err)
	}
	dismissEnv := sink.waitForMethod(t, notify.MethodDismiss, 2*time.Second)
	if dismissEnv["jsonrpc"] != "2.0" {
		t.Fatalf("notify.dismiss jsonrpc = %v, want 2.0", dismissEnv["jsonrpc"])
	}
	if _, hasID := dismissEnv["id"]; hasID {
		t.Fatalf("notify.dismiss notification must not have id")
	}
	dismissParams := dismissEnv["params"].(map[string]any)
	if dismissParams["key"] != "chat|sender" {
		t.Fatalf("notify.dismiss params.key = %v, want chat|sender", dismissParams["key"])
	}
}

func TestNetworkChangedTriggersReconnect(t *testing.T) {
	var created *fakeService
	b := newBridge(func(_ context.Context, opts service.Options) (bridgeService, error) {
		created = newFakeService(opts)
		return created, nil
	})

	// No-op before start.
	b.networkChanged()

	if err := b.start(t.TempDir(), nil, "2.0.0"); err != nil {
		t.Fatalf("start: %v", err)
	}
	t.Cleanup(b.stop)
	<-created.runStarted

	b.networkChanged()
	b.networkChanged()

	if got := created.reconnectCount.Load(); got != 2 {
		t.Fatalf("reconnectCount = %d, want 2", got)
	}
}

func TestSetTimeZonePassesLocationToService(t *testing.T) {
	var capturedLoc *time.Location
	b := newBridge(func(_ context.Context, opts service.Options) (bridgeService, error) {
		capturedLoc = opts.Location
		return newFakeService(opts), nil
	})
	logger := &testLogger{}
	b.setLogger(logger)

	b.setTimeZone("Europe/Istanbul")
	// Invalid zone must be ignored without overwriting valid zone.
	b.setTimeZone("Invalid/Zone_Does_Not_Exist")

	if err := b.start(t.TempDir(), nil, "2.0.0"); err != nil {
		t.Fatalf("start: %v", err)
	}
	t.Cleanup(b.stop)

	if capturedLoc == nil {
		t.Fatal("expected non-nil Location passed to service.Options")
	}
	if capturedLoc.String() != "Europe/Istanbul" {
		t.Fatalf("Location = %q, want Europe/Istanbul", capturedLoc.String())
	}

	foundWarn := false
	for _, e := range logger.snapshot() {
		if e.level == "warn" && strings.Contains(e.msg, "failed to load time zone") {
			foundWarn = true
			break
		}
	}
	if !foundWarn {
		t.Fatalf("expected warning log for invalid timezone, got: %+v", logger.snapshot())
	}
}

func TestPanicRecoveryInSinkCallRunAndLogger(t *testing.T) {
	var created *fakeService
	b := newBridge(func(_ context.Context, opts service.Options) (bridgeService, error) {
		created = newFakeService(opts)
		created.statusFn = func(context.Context) (model.Status, error) {
			panic("status boom")
		}
		return created, nil
	})
	logger := &testLogger{}
	b.setLogger(logger)

	var sinkCalls atomic.Int32
	sink := newChanSink(8)
	sink.onCall = func(string) {
		if sinkCalls.Add(1) == 1 {
			panic("sink boom")
		}
	}

	if err := b.start(t.TempDir(), sink, "2.0.0"); err != nil {
		t.Fatalf("start: %v", err)
	}
	t.Cleanup(b.stop)
	<-created.runStarted

	// 1) Panic in Call is recovered and converted to JSON-RPC error envelope.
	resp := b.call(`{"jsonrpc":"2.0","id":99,"method":"status.get"}`)
	var env map[string]any
	if err := json.Unmarshal([]byte(resp), &env); err != nil {
		t.Fatalf("unmarshal panic response: %v", err)
	}
	if env["id"] != float64(99) {
		t.Fatalf("id = %v, want 99", env["id"])
	}
	errObj := env["error"].(map[string]any)
	if errObj["code"] != float64(api.CodeInternalError) {
		t.Fatalf("code = %v, want -32603", errObj["code"])
	}

	// 2) Panic in EventSink.OnEvent is recovered and subsequent events still arrive.
	created.eventsCh <- api.Event{Method: api.EventContactsChanged, Params: struct{}{}}
	created.eventsCh <- api.Event{Method: api.EventPairQR, Params: api.PairQRParams{Code: "qr-data"}}
	qrEnv := sink.waitForMethod(t, api.EventPairQR, 2*time.Second)
	if qrEnv["params"].(map[string]any)["code"] != "qr-data" {
		t.Fatalf("unexpected qr event after sink panic: %+v", qrEnv)
	}

	// 3) Panic in Logger.Log does not crash the process.
	b.setLogger(&testLogger{panicOn: true})
	b.setTimeZone("Invalid/Again")
}

func TestStartErrorLeavesBridgeStopped(t *testing.T) {
	b := newBridge(func(context.Context, service.Options) (bridgeService, error) {
		return nil, errors.New("boom")
	})

	if err := b.start(t.TempDir(), nil, "2.0.0"); err == nil {
		t.Fatal("expected start error")
	}
	if b.isRunning() {
		t.Fatal("bridge must remain stopped after failed start")
	}
}

func TestTopLevelFunctions(t *testing.T) {
	Stop()
	if IsRunning() {
		t.Fatal("expected IsRunning() == false before Start")
	}

	preResp := Call(`{"jsonrpc":"2.0","id":1,"method":"status.get"}`)
	if !strings.Contains(preResp, `"error"`) {
		t.Fatalf("expected error envelope before Start, got: %s", preResp)
	}

	SetLogger(nil)
	SetTimeZone("Europe/Istanbul")

	sink := newChanSink(16)
	if err := Start(t.TempDir(), sink, "2.0.0"); err != nil {
		t.Fatalf("Start failed: %v", err)
	}
	t.Cleanup(Stop)

	if !IsRunning() {
		t.Fatal("expected IsRunning() == true after Start")
	}
	NetworkChanged()

	resp := Call(`{"jsonrpc":"2.0","id":2,"method":"status.get"}`)
	if !strings.Contains(resp, `"platform":"android"`) {
		t.Fatalf("expected android platform in status.get, got: %s", resp)
	}

	Stop()
	if IsRunning() {
		t.Fatal("expected IsRunning() == false after Stop")
	}
}
