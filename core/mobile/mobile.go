// Package wwmobile exposes a gomobile-compatible bridge to the Who Writes core
// service for Android (docs/ARCHITECTURE.md §3.1, §9, §10).
//
// All exported symbols obey gomobile bind restrictions (primitive types,
// interfaces, and error).
package wwmobile

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"runtime"
	"runtime/debug"
	"strings"
	"sync"
	"time"
	_ "time/tzdata"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/notify"
	"github.com/omerseyfettinozd/who-writes/core/service"
)

// EventSink receives JSON-RPC 2.0 notification envelopes from the core service
// (status.changed, session.upsert, pair.*, contacts.changed, notify.show,
// notify.dismiss). Implemented by Android/Kotlin host code.
type EventSink interface {
	OnEvent(json string)
}

// Logger optionally receives structured log lines from the Go core.
type Logger interface {
	Log(level string, msg string)
}

// Start initializes and runs the core service in background goroutines.
// Calling Start while already running is a no-op and returns nil.
func Start(dataDir string, sink EventSink, version string) error {
	return defaultBridge.start(dataDir, sink, version)
}

// Stop gracefully shuts down the running core service. Safe to call when
// already stopped or multiple times.
func Stop() {
	defaultBridge.stop()
}

// Call executes a single JSON-RPC 2.0 request envelope against the running
// core router and returns the JSON-RPC 2.0 response envelope. If the service
// is not running, Call returns a JSON-RPC error envelope.
func Call(requestJSON string) string {
	return defaultBridge.call(requestJSON)
}

// IsRunning reports whether the core service is currently active.
func IsRunning() bool {
	return defaultBridge.isRunning()
}

// NetworkChanged triggers a WhatsApp reconnection attempt when paired.
func NetworkChanged() {
	defaultBridge.networkChanged()
}

// SetLogger registers an optional host logger. Passing nil disables host logging.
func SetLogger(l Logger) {
	defaultBridge.setLogger(l)
}

// SetTimeZone sets the IANA time zone (for example "Europe/Istanbul") used by
// the core service on Android where time.Local may default to UTC. Call before
// Start so quiet hours, notification timestamps, and daily stats use local time.
func SetTimeZone(name string) {
	defaultBridge.setTimeZone(name)
}

// ---------- internal bridge implementation ----------

type bridgeService interface {
	api.Backend
	Run(ctx context.Context) error
	Close() error
	Subscribe() (<-chan api.Event, func())
	Reconnect()
}

var _ bridgeService = (*service.Service)(nil)

type serviceFactory func(ctx context.Context, opts service.Options) (bridgeService, error)

func defaultServiceFactory(ctx context.Context, opts service.Options) (bridgeService, error) {
	return service.New(ctx, opts)
}

type bridgeState int

const (
	stateStopped bridgeState = iota
	stateStarting
	stateRunning
	stateStopping
)

type bridge struct {
	factory serviceFactory

	logBox *loggerBox
	slog   *slog.Logger

	mu        sync.Mutex
	state     bridgeState
	startDone chan struct{}
	stopDone  chan struct{}
	loc       *time.Location

	srv     bridgeService
	router  *api.Router
	cancel  context.CancelFunc
	callCtx context.Context
	unsub   func()
	runDone chan struct{}
	subDone chan struct{}

	sinkMu sync.Mutex
}

func newBridge(factory serviceFactory) *bridge {
	if factory == nil {
		factory = defaultServiceFactory
	}
	box := &loggerBox{}
	return &bridge{
		factory: factory,
		logBox:  box,
		slog:    slog.New(newBridgeLogHandler(box)),
	}
}

var defaultBridge = newBridge(defaultServiceFactory)

func (b *bridge) setLogger(l Logger) {
	defer b.recoverLog("SetLogger")
	b.logBox.set(l)
}

func (b *bridge) setTimeZone(name string) {
	defer b.recoverLog("SetTimeZone")
	trimmed := strings.TrimSpace(name)
	if trimmed == "" {
		return
	}
	loc, err := time.LoadLocation(trimmed)
	if err != nil {
		b.slog.Warn("failed to load time zone", "name", trimmed, "error", err)
		return
	}
	b.mu.Lock()
	b.loc = loc
	b.mu.Unlock()
	b.slog.Info("time zone configured", "name", loc.String())
}

func (b *bridge) location() *time.Location {
	b.mu.Lock()
	loc := b.loc
	b.mu.Unlock()
	if loc != nil {
		return loc
	}
	return time.Local
}

func (b *bridge) start(dataDir string, sink EventSink, version string) (err error) {
	defer func() {
		if r := recover(); r != nil {
			b.logPanic("Start", r)
			err = fmt.Errorf("wwmobile: start panic: %v", r)
		}
	}()

	for {
		b.mu.Lock()
		switch b.state {
		case stateRunning, stateStarting:
			b.mu.Unlock()
			return nil
		case stateStopping:
			waitCh := b.stopDone
			b.mu.Unlock()
			if waitCh != nil {
				<-waitCh
			}
			continue
		case stateStopped:
			b.state = stateStarting
			startDone := make(chan struct{})
			b.startDone = startDone
			loc := b.loc
			b.mu.Unlock()

			return b.startLockedTransition(dataDir, sink, version, loc, startDone)
		}
	}
}

func (b *bridge) startLockedTransition(
	dataDir string,
	sink EventSink,
	version string,
	loc *time.Location,
	startDone chan struct{},
) (err error) {
	committed := false
	defer func() {
		if !committed {
			b.mu.Lock()
			if b.state == stateStarting {
				b.state = stateStopped
			}
			b.startDone = nil
			b.mu.Unlock()
			close(startDone)
		}
	}()

	if strings.TrimSpace(dataDir) == "" {
		return fmt.Errorf("wwmobile: dataDir is required")
	}

	// Android has no writable /tmp; give SQLite (and anything else using
	// os.TempDir) a private temp directory inside the app's data dir.
	if runtime.GOOS == "android" {
		if tmp := filepath.Join(dataDir, "tmp"); os.MkdirAll(tmp, 0o700) == nil {
			_ = os.Setenv("TMPDIR", tmp)
		}
	}

	runCtx, cancel := context.WithCancel(context.Background())

	notifier := notify.NewCallback(func(method string, payload []byte) {
		b.emitJSONEvent(sink, api.Event{
			Method: method,
			Params: json.RawMessage(payload),
		})
	})

	opts := service.Options{
		DataDir:  dataDir,
		Platform: "android",
		Version:  version,
		Log:      b.slog,
		Notifier: notifier,
		Location: loc,
	}

	srv, err := b.factory(runCtx, opts)
	if err != nil {
		cancel()
		return fmt.Errorf("wwmobile: create service: %w", err)
	}

	eventsCh, unsub := srv.Subscribe()
	router := api.NewRouter(srv, b.slog)
	runDone := make(chan struct{})
	subDone := make(chan struct{})

	b.mu.Lock()
	b.srv = srv
	b.router = router
	b.cancel = cancel
	b.callCtx = runCtx
	b.unsub = unsub
	b.runDone = runDone
	b.subDone = subDone
	b.state = stateRunning
	b.startDone = nil
	committed = true
	b.mu.Unlock()
	close(startDone)

	go b.forwardEvents(runCtx, eventsCh, sink, subDone)
	go b.runService(runCtx, srv, runDone)

	b.slog.Info("mobile core started", "version", version)
	return nil
}

func (b *bridge) runService(ctx context.Context, srv bridgeService, done chan struct{}) {
	defer close(done)
	defer b.recoverLog("service.Run")

	if err := srv.Run(ctx); err != nil && ctx.Err() == nil {
		b.slog.Error("service run exited with error", "error", err)
	}
}

func (b *bridge) forwardEvents(ctx context.Context, ch <-chan api.Event, sink EventSink, done chan struct{}) {
	defer close(done)
	defer b.recoverLog("eventForwarder")

	for {
		select {
		case <-ctx.Done():
			return
		case ev, ok := <-ch:
			if !ok {
				return
			}
			b.emitJSONEvent(sink, ev)
		}
	}
}

func (b *bridge) emitJSONEvent(sink EventSink, ev api.Event) {
	if sink == nil {
		return
	}
	encoded, err := api.EncodeEvent(ev)
	if err != nil {
		b.slog.Warn("failed to encode event", "method", ev.Method, "error", err)
		return
	}
	b.emitRaw(sink, string(encoded))
}

func (b *bridge) emitRaw(sink EventSink, payload string) {
	if sink == nil {
		return
	}
	b.sinkMu.Lock()
	defer b.sinkMu.Unlock()
	defer b.recoverLog("EventSink.OnEvent")
	sink.OnEvent(payload)
}

func (b *bridge) stop() {
	defer b.recoverLog("Stop")

	for {
		b.mu.Lock()
		switch b.state {
		case stateStopped:
			b.mu.Unlock()
			return
		case stateStarting:
			waitCh := b.startDone
			b.mu.Unlock()
			if waitCh != nil {
				<-waitCh
			}
			continue
		case stateStopping:
			waitCh := b.stopDone
			b.mu.Unlock()
			if waitCh != nil {
				<-waitCh
			}
			return
		case stateRunning:
			b.state = stateStopping
			stopDone := make(chan struct{})
			b.stopDone = stopDone

			srv := b.srv
			cancel := b.cancel
			unsub := b.unsub
			runDone := b.runDone
			subDone := b.subDone

			b.srv = nil
			b.router = nil
			b.cancel = nil
			b.callCtx = nil
			b.unsub = nil
			b.runDone = nil
			b.subDone = nil
			b.mu.Unlock()

			defer func() {
				b.mu.Lock()
				b.state = stateStopped
				b.stopDone = nil
				b.mu.Unlock()
				close(stopDone)
			}()

			if cancel != nil {
				cancel()
			}
			if runDone != nil {
				<-runDone
			}
			if unsub != nil {
				unsub()
			}
			if subDone != nil {
				<-subDone
			}
			if srv != nil {
				if err := srv.Close(); err != nil {
					b.slog.Warn("service close returned error", "error", err)
				}
			}
			b.slog.Info("mobile core stopped")
			return
		}
	}
}

func (b *bridge) call(requestJSON string) (resp string) {
	defer func() {
		if r := recover(); r != nil {
			b.logPanic("Call", r)
			resp = errorEnvelope(requestJSON, api.CodeInternalError, fmt.Sprintf("internal panic: %v", r))
		}
	}()

	b.mu.Lock()
	router := b.router
	ctx := b.callCtx
	b.mu.Unlock()

	if router == nil {
		return errorEnvelope(requestJSON, api.CodeInternalError, "service not running")
	}
	if ctx == nil {
		ctx = context.Background()
	}

	out := router.Handle(ctx, []byte(requestJSON))
	if len(out) == 0 {
		return ""
	}
	return string(out)
}

func (b *bridge) isRunning() bool {
	defer b.recoverLog("IsRunning")
	b.mu.Lock()
	running := b.state == stateRunning
	b.mu.Unlock()
	return running
}

func (b *bridge) networkChanged() {
	defer b.recoverLog("NetworkChanged")
	b.mu.Lock()
	srv := b.srv
	b.mu.Unlock()
	if srv != nil {
		srv.Reconnect()
	}
}

func (b *bridge) recoverLog(op string) {
	if r := recover(); r != nil {
		b.logPanic(op, r)
	}
}

func (b *bridge) logPanic(op string, r any) {
	b.slog.Error("recovered panic in mobile bridge",
		"op", op,
		"panic", fmt.Sprint(r),
		"stack", string(debug.Stack()),
	)
}

type idPeek struct {
	ID json.RawMessage `json:"id"`
}

type rpcErrorEnvelope struct {
	JSONRPC string        `json:"jsonrpc"`
	ID      any           `json:"id"`
	Error   *api.RPCError `json:"error"`
}

func errorEnvelope(requestJSON string, code int, msg string) string {
	var id any
	trimmed := bytes.TrimSpace([]byte(requestJSON))
	if len(trimmed) > 0 && trimmed[0] == '{' {
		var peek idPeek
		if err := json.Unmarshal(trimmed, &peek); err == nil && len(bytes.TrimSpace(peek.ID)) > 0 {
			id = peek.ID
		}
	}

	b, err := json.Marshal(rpcErrorEnvelope{
		JSONRPC: "2.0",
		ID:      id,
		Error:   api.NewError(code, msg),
	})
	if err != nil {
		return `{"jsonrpc":"2.0","id":null,"error":{"code":-32603,"message":"internal marshal error"}}`
	}
	return string(b)
}
