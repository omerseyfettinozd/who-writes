package main

import (
	"bytes"
	"context"
	"encoding/json"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/engine"
	"github.com/omerseyfettinozd/who-writes/core/internal/desktop"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

type fakeAutostart struct {
	mu          sync.Mutex
	installed   bool
	installedAt string
	uninstalls  int
}

func (f *fakeAutostart) Install(execPath string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.installed = true
	f.installedAt = execPath
	return nil
}

func (f *fakeAutostart) Uninstall() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.installed = false
	f.uninstalls++
	return nil
}

func (f *fakeAutostart) IsInstalled() (bool, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.installed, nil
}

type fakeTray struct {
	mu      sync.Mutex
	updates []desktop.TrayState
	closed  bool
}

func (f *fakeTray) Start(context.Context) error { return nil }
func (f *fakeTray) Update(st desktop.TrayState) {
	f.mu.Lock()
	f.updates = append(f.updates, st)
	f.mu.Unlock()
}
func (f *fakeTray) Close() error {
	f.mu.Lock()
	f.closed = true
	f.mu.Unlock()
	return nil
}
func (f *fakeTray) lastState() desktop.TrayState {
	f.mu.Lock()
	defer f.mu.Unlock()
	if len(f.updates) == 0 {
		return desktop.TrayState{}
	}
	return f.updates[len(f.updates)-1]
}

type fakeClock struct {
	mu     sync.Mutex
	now    time.Time
	timers []*fakeTimer
}

type fakeTimer struct {
	clock   *fakeClock
	fireAt  time.Time
	fn      func()
	stopped bool
	fired   bool
}

func (t *fakeTimer) Stop() bool {
	t.clock.mu.Lock()
	defer t.clock.mu.Unlock()
	wasActive := !t.stopped && !t.fired
	t.stopped = true
	return wasActive
}

func (c *fakeClock) Now() time.Time {
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.now
}

func (c *fakeClock) AfterFunc(d time.Duration, f func()) engine.Timer {
	c.mu.Lock()
	defer c.mu.Unlock()
	t := &fakeTimer{clock: c, fireAt: c.now.Add(d), fn: f}
	c.timers = append(c.timers, t)
	return t
}

func (c *fakeClock) Advance(d time.Duration) {
	c.mu.Lock()
	c.now = c.now.Add(d)
	var ready []*fakeTimer
	for _, t := range c.timers {
		if !t.stopped && !t.fired && !t.fireAt.After(c.now) {
			t.fired = true
			ready = append(ready, t)
		}
	}
	c.mu.Unlock()

	for _, t := range ready {
		t.fn()
	}
}

type stubSettingsBackend struct {
	api.Backend
	mu       sync.Mutex
	settings model.Settings
}

func (s *stubSettingsBackend) SettingsSet(_ context.Context, patch json.RawMessage) (model.Settings, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if err := json.Unmarshal(patch, &s.settings); err != nil {
		return model.Settings{}, err
	}
	return s.settings, nil
}

func TestVersionFlag(t *testing.T) {
	var stdout, stderr bytes.Buffer
	code := run(context.Background(), []string{"--version"}, &stdout, &stderr, defaultDaemonDeps())
	if code != 0 {
		t.Fatalf("got exit code %d, want 0 (stderr=%q)", code, stderr.String())
	}
	if !strings.HasPrefix(stdout.String(), "whowritesd ") {
		t.Fatalf("unexpected version output %q", stdout.String())
	}
}

func TestAutostartFlags(t *testing.T) {
	auto := &fakeAutostart{}
	deps := defaultDaemonDeps()
	deps.autostart = auto
	deps.executable = func() (string, error) { return "/opt/who-writes/whowritesd", nil }

	var stdout, stderr bytes.Buffer
	if code := run(context.Background(), []string{"--install-autostart"}, &stdout, &stderr, deps); code != 0 {
		t.Fatalf("install-autostart exit %d, stderr=%q", code, stderr.String())
	}
	if !auto.installed || auto.installedAt != "/opt/who-writes/whowritesd" {
		t.Fatalf("unexpected autostart state: %+v", auto)
	}

	stdout.Reset()
	stderr.Reset()
	if code := run(context.Background(), []string{"--uninstall-autostart"}, &stdout, &stderr, deps); code != 0 {
		t.Fatalf("uninstall-autostart exit %d, stderr=%q", code, stderr.String())
	}
	if auto.installed || auto.uninstalls != 1 {
		t.Fatalf("expected autostart uninstalled: %+v", auto)
	}

	if code := run(context.Background(), []string{"--install-autostart", "--uninstall-autostart"}, &stdout, &stderr, deps); code != 2 {
		t.Fatalf("conflicting flags exit %d, want 2", code)
	}
}

func TestSecondInstanceProbesAPIAndExitsZero(t *testing.T) {
	dir := t.TempDir()
	lock, err := desktop.AcquireLock(dir)
	if err != nil {
		t.Fatalf("AcquireLock: %v", err)
	}
	defer func() { _ = lock.Unlock() }()

	router := api.NewRouter(nil, nil)
	srv := api.NewServer(router, nil, dir, nil)
	ts := httptest.NewServer(srv.Handler())
	defer ts.Close()

	u, _ := url.Parse(ts.URL)
	port, _ := strconv.Atoi(u.Port())
	raw, _ := json.Marshal(api.DiscoveryFile{Port: port, Token: srv.Token()})
	if err := os.WriteFile(filepath.Join(dir, "api.json"), raw, 0o600); err != nil {
		t.Fatalf("write api.json: %v", err)
	}

	var stdout, stderr bytes.Buffer
	code := run(context.Background(), []string{"--data-dir", dir, "--no-tray"}, &stdout, &stderr, defaultDaemonDeps())
	if code != 0 {
		t.Fatalf("second instance exit %d, want 0 (stderr=%q)", code, stderr.String())
	}
	if !strings.Contains(stdout.String(), "zaten çalışıyor") {
		t.Fatalf("expected 'zaten çalışıyor' output, got %q", stdout.String())
	}
}

func TestTrayControllerPauseToggleAndExpiryAndAutostartReaction(t *testing.T) {
	start := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	clk := &fakeClock{now: start}
	tr := &fakeTray{}
	inner := &stubSettingsBackend{settings: model.DefaultSettings()}
	auto := &fakeAutostart{}

	ctrl := newTrayController(clk, nil, model.ConnUnpaired, 0)
	backend := newDaemonBackend(inner, inner.settings, func(prev, next model.Settings) {
		if prev.Autostart != next.Autostart {
			_ = desktop.ApplyAutostart(auto, next.Autostart, "/usr/bin/whowritesd")
		}
		ctrl.HandleSettings(next)
	})
	ctrl.SetBackend(backend)
	ctrl.AttachTray(tr)

	if st := tr.lastState(); st.Conn != model.ConnUnpaired || st.Paused {
		t.Fatalf("unexpected initial tray state: %+v", st)
	}

	// Simulate status.changed event.
	evCh := make(chan api.Event, 1)
	watchCtx, watchCancel := context.WithCancel(context.Background())
	watchDone := make(chan struct{})
	go func() {
		defer close(watchDone)
		ctrl.WatchEvents(watchCtx, evCh)
	}()
	evCh <- api.Event{Method: api.EventStatusChanged, Params: model.Status{Conn: model.ConnConnected}}
	watchCancel()
	<-watchDone

	// Ensure status update arrived before channel close or via HandleStatus directly.
	ctrl.HandleStatus(model.Status{Conn: model.ConnConnected})
	if st := tr.lastState(); st.Conn != model.ConnConnected {
		t.Fatalf("expected connected state, got %+v", st)
	}

	// Toggle pause on -> should set pausedUntil = now + 1h and flip Paused=true.
	ctrl.TogglePause(context.Background())
	if st := tr.lastState(); !st.Paused {
		t.Fatalf("expected paused=true after toggle, got %+v", st)
	}
	wantUntil := start.Add(time.Hour).UnixMilli()
	if inner.settings.PausedUntil != wantUntil {
		t.Fatalf("pausedUntil = %d, want %d", inner.settings.PausedUntil, wantUntil)
	}

	// Advance fake clock 1 hour -> expiry timer flips tray back to Paused=false.
	clk.Advance(time.Hour)
	if st := tr.lastState(); st.Paused {
		t.Fatalf("expected paused=false after 1h expiry, got %+v", st)
	}

	// Toggle pause on then immediately off -> resumes with pausedUntil=0.
	ctrl.TogglePause(context.Background())
	if !tr.lastState().Paused {
		t.Fatal("expected paused=true")
	}
	ctrl.TogglePause(context.Background())
	if tr.lastState().Paused || inner.settings.PausedUntil != 0 {
		t.Fatalf("expected resumed state, paused=%v until=%d", tr.lastState().Paused, inner.settings.PausedUntil)
	}

	// SettingsSet toggling autostart false -> calls Uninstall.
	if _, err := backend.SettingsSet(context.Background(), json.RawMessage(`{"autostart":false}`)); err != nil {
		t.Fatalf("SettingsSet autostart=false: %v", err)
	}
	if auto.uninstalls != 1 {
		t.Fatalf("expected 1 autostart uninstall, got %d", auto.uninstalls)
	}

	// SettingsSet toggling autostart true -> calls Install.
	if _, err := backend.SettingsSet(context.Background(), json.RawMessage(`{"autostart":true}`)); err != nil {
		t.Fatalf("SettingsSet autostart=true: %v", err)
	}
	if !auto.installed || auto.installedAt != "/usr/bin/whowritesd" {
		t.Fatalf("expected autostart installed, got %+v", auto)
	}

	ctrl.Stop()
}
