package main

import (
	"context"
	"encoding/json"
	"fmt"
	"log/slog"
	"sync"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/engine"
	"github.com/omerseyfettinozd/who-writes/core/internal/desktop"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

const trayPauseDuration = time.Hour

// daemonBackend wraps api.Backend so whowritesd can react to settings.set
// updates (such as autostart toggles and pausedUntil changes) without
// modifying core/service or core/api.
type daemonBackend struct {
	api.Backend
	onSettings func(prev, next model.Settings)

	mu   sync.Mutex
	last model.Settings
}

func newDaemonBackend(inner api.Backend, initial model.Settings, onSettings func(prev, next model.Settings)) *daemonBackend {
	return &daemonBackend{
		Backend:    inner,
		onSettings: onSettings,
		last:       initial,
	}
}

func (b *daemonBackend) SettingsSet(ctx context.Context, patch json.RawMessage) (model.Settings, error) {
	updated, err := b.Backend.SettingsSet(ctx, patch)
	if err != nil {
		return model.Settings{}, err
	}
	b.mu.Lock()
	prev := b.last
	b.last = updated
	b.mu.Unlock()

	if b.onSettings != nil {
		b.onSettings(prev, updated)
	}
	return updated, nil
}

// trayController synchronizes daemon connection status and pause state with
// the platform system tray and schedules automatic unpause label refresh via an
// injected engine.Clock.
type trayController struct {
	clock   engine.Clock
	log     *slog.Logger
	backend api.Backend

	mu          sync.Mutex
	tray        desktop.Tray
	conn        string
	pausedUntil int64
	expiryTimer engine.Timer
	stopped     bool
}

func newTrayController(clock engine.Clock, log *slog.Logger, initialConn string, initialPausedUntil int64) *trayController {
	if clock == nil {
		clock = engine.SystemClock()
	}
	if log == nil {
		log = slog.Default()
	}
	return &trayController{
		clock:       clock,
		log:         log,
		conn:        initialConn,
		pausedUntil: initialPausedUntil,
	}
}

func (c *trayController) SetBackend(b api.Backend) {
	c.mu.Lock()
	c.backend = b
	c.mu.Unlock()
}

func (c *trayController) AttachTray(tr desktop.Tray) {
	c.mu.Lock()
	c.tray = tr
	state := c.currentStateLocked()
	c.scheduleExpiryLocked()
	c.mu.Unlock()

	if tr != nil {
		tr.Update(state)
	}
}

func (c *trayController) InitialState() desktop.TrayState {
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.currentStateLocked()
}

func (c *trayController) HandleStatus(st model.Status) {
	c.mu.Lock()
	c.conn = st.Conn
	tr := c.tray
	state := c.currentStateLocked()
	c.mu.Unlock()

	if tr != nil {
		tr.Update(state)
	}
}

func (c *trayController) HandleSettings(cfg model.Settings) {
	c.mu.Lock()
	c.pausedUntil = cfg.PausedUntil
	c.scheduleExpiryLocked()
	tr := c.tray
	state := c.currentStateLocked()
	c.mu.Unlock()

	if tr != nil {
		tr.Update(state)
	}
}

func (c *trayController) TogglePause(ctx context.Context) {
	c.mu.Lock()
	b := c.backend
	now := c.clock.Now()
	isPaused := c.pausedUntil > now.UnixMilli()
	c.mu.Unlock()

	if b == nil {
		return
	}

	var nextUntil int64
	if !isPaused {
		nextUntil = now.Add(trayPauseDuration).UnixMilli()
	}
	patch := json.RawMessage(fmt.Sprintf(`{"pausedUntil":%d}`, nextUntil))
	callCtx, cancel := context.WithTimeout(ctx, 5*time.Second)
	defer cancel()

	if _, err := b.SettingsSet(callCtx, patch); err != nil {
		c.log.Warn("failed to toggle pause from tray", "pausedUntil", nextUntil, "error", err)
	}
}

func (c *trayController) WatchEvents(ctx context.Context, events <-chan api.Event) {
	for {
		select {
		case <-ctx.Done():
			return
		case ev, ok := <-events:
			if !ok {
				return
			}
			if ev.Method != api.EventStatusChanged {
				continue
			}
			switch st := ev.Params.(type) {
			case model.Status:
				c.HandleStatus(st)
			case *model.Status:
				if st != nil {
					c.HandleStatus(*st)
				}
			}
		}
	}
}

func (c *trayController) Stop() {
	c.mu.Lock()
	c.stopped = true
	if c.expiryTimer != nil {
		c.expiryTimer.Stop()
		c.expiryTimer = nil
	}
	c.tray = nil
	c.mu.Unlock()
}

func (c *trayController) currentStateLocked() desktop.TrayState {
	nowMs := c.clock.Now().UnixMilli()
	return desktop.TrayState{
		Conn:   c.conn,
		Paused: c.pausedUntil > nowMs,
	}
}

func (c *trayController) scheduleExpiryLocked() {
	if c.expiryTimer != nil {
		c.expiryTimer.Stop()
		c.expiryTimer = nil
	}
	if c.stopped {
		return
	}
	nowMs := c.clock.Now().UnixMilli()
	if c.pausedUntil <= nowMs {
		return
	}
	delay := time.Duration(c.pausedUntil-nowMs) * time.Millisecond
	c.expiryTimer = c.clock.AfterFunc(delay, c.onPauseExpired)
}

func (c *trayController) onPauseExpired() {
	c.mu.Lock()
	if c.stopped {
		c.mu.Unlock()
		return
	}
	c.expiryTimer = nil
	tr := c.tray
	state := c.currentStateLocked()
	c.mu.Unlock()

	if tr != nil {
		tr.Update(state)
	}
}
