//go:build linux && !android

package notify

import (
	"context"
	"fmt"
	"log/slog"
	"sync"
	"time"

	"github.com/godbus/dbus/v5"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	dbusNotifyDest   = "org.freedesktop.Notifications"
	dbusNotifyPath   = dbus.ObjectPath("/org/freedesktop/Notifications")
	dbusNotifyIface  = "org.freedesktop.Notifications"
	dbusClosedSignal = "org.freedesktop.Notifications.NotificationClosed"
	dbusDesktopEntry = "who-writes"
	dbusCategory     = "im.received"
	defaultAppName   = "Who Writes"

	// dbusCallTimeout bounds every D-Bus call so a hung notification daemon
	// cannot stall the caller (the service event pump).
	dbusCallTimeout = 3 * time.Second
)

// dbusBackend abstracts the D-Bus notification calls so dbusNotifier can be
// unit tested without a live session bus.
type dbusBackend interface {
	Notify(appName string, replacesID uint32, appIcon, summary, body string, actions []string, hints map[string]dbus.Variant, expireTimeout int32) (uint32, error)
	CloseNotification(id uint32) error
	Close() error
}

type realDBusBackend struct {
	conn *dbus.Conn
	obj  dbus.BusObject
	sig  chan *dbus.Signal
}

func (b *realDBusBackend) Notify(appName string, replacesID uint32, appIcon, summary, body string, actions []string, hints map[string]dbus.Variant, expireTimeout int32) (uint32, error) {
	var id uint32
	ctx, cancel := context.WithTimeout(context.Background(), dbusCallTimeout)
	defer cancel()
	call := b.obj.CallWithContext(
		ctx,
		dbusNotifyIface+".Notify",
		0,
		appName,
		replacesID,
		appIcon,
		summary,
		body,
		actions,
		hints,
		expireTimeout,
	)
	if err := call.Store(&id); err != nil {
		return 0, err
	}
	return id, nil
}

func (b *realDBusBackend) CloseNotification(id uint32) error {
	ctx, cancel := context.WithTimeout(context.Background(), dbusCallTimeout)
	defer cancel()
	return b.obj.CallWithContext(ctx, dbusNotifyIface+".CloseNotification", 0, id).Store()
}

func (b *realDBusBackend) Close() error {
	b.conn.RemoveSignal(b.sig)
	_ = b.conn.RemoveMatchSignal(
		dbus.WithMatchObjectPath(dbusNotifyPath),
		dbus.WithMatchInterface(dbusNotifyIface),
		dbus.WithMatchMember("NotificationClosed"),
	)
	return b.conn.Close()
}

type dbusNotifier struct {
	appName  string
	iconPath string
	log      *slog.Logger
	backend  dbusBackend
	ids      *idMap

	opMu   sync.Mutex
	closed bool

	closeOnce sync.Once
	stopCh    chan struct{}
	wg        sync.WaitGroup
}

// NewSystem connects to the Linux session D-Bus and returns a freedesktop
// Notifications Notifier. Returns an error if the session bus is unavailable.
func NewSystem(appName, iconPath string, log *slog.Logger) (Notifier, error) {
	conn, err := dbus.ConnectSessionBus()
	if err != nil {
		return nil, fmt.Errorf("notify: connect session bus: %w", err)
	}

	if err := conn.AddMatchSignal(
		dbus.WithMatchObjectPath(dbusNotifyPath),
		dbus.WithMatchInterface(dbusNotifyIface),
		dbus.WithMatchMember("NotificationClosed"),
	); err != nil {
		_ = conn.Close()
		return nil, fmt.Errorf("notify: subscribe NotificationClosed: %w", err)
	}

	sigCh := make(chan *dbus.Signal, 32)
	conn.Signal(sigCh)

	backend := &realDBusBackend{
		conn: conn,
		obj:  conn.Object(dbusNotifyDest, dbusNotifyPath),
		sig:  sigCh,
	}

	n := newDBusNotifier(appName, iconPath, log, backend, sigCh)
	return n, nil
}

func newDBusNotifier(appName, iconPath string, log *slog.Logger, backend dbusBackend, sigCh <-chan *dbus.Signal) *dbusNotifier {
	if appName == "" {
		appName = defaultAppName
	}
	n := &dbusNotifier{
		appName:  appName,
		iconPath: iconPath,
		log:      loggerOrDiscard(log),
		backend:  backend,
		ids:      newIDMap(),
		stopCh:   make(chan struct{}),
	}
	if sigCh != nil {
		n.wg.Add(1)
		go n.watchClosed(sigCh)
	}
	return n
}

func (d *dbusNotifier) watchClosed(sigCh <-chan *dbus.Signal) {
	defer d.wg.Done()
	for {
		select {
		case <-d.stopCh:
			return
		case sig, ok := <-sigCh:
			if !ok {
				return
			}
			if sig == nil || sig.Name != dbusClosedSignal || len(sig.Body) < 1 {
				continue
			}
			if id, ok := sig.Body[0].(uint32); ok {
				d.ids.closed(id)
			}
		}
	}
}

func (d *dbusNotifier) Show(n model.Notification) error {
	d.opMu.Lock()
	defer d.opMu.Unlock()
	if d.closed {
		return errClosed
	}

	replacesID := d.ids.replacesID(n.Key)
	if n.Kind == model.KindGhost && replacesID != 0 {
		// Replacing the typing notification is a silent in-place update on
		// many desktops; close it and send a fresh one so the ghost pops up.
		if err := d.backend.CloseNotification(replacesID); err != nil {
			d.log.Debug("notify: close typing notification before ghost", "id", replacesID, "error", err)
		}
		d.ids.take(n.Key)
		replacesID = 0
	}
	hints := buildDBusHints(n)
	timeout := dbusExpireTimeout(n.Kind)

	id, err := d.backend.Notify(
		d.appName,
		replacesID,
		d.iconPath,
		n.Title,
		n.Body,
		[]string{},
		hints,
		timeout,
	)
	if err != nil {
		return fmt.Errorf("notify: dbus Notify: %w", err)
	}
	d.ids.record(n.Key, id)
	return nil
}

func (d *dbusNotifier) Dismiss(key string) error {
	d.opMu.Lock()
	defer d.opMu.Unlock()
	if d.closed {
		return errClosed
	}

	id, ok := d.ids.take(key)
	if !ok {
		return nil
	}
	if err := d.backend.CloseNotification(id); err != nil {
		return fmt.Errorf("notify: dbus CloseNotification(%d): %w", id, err)
	}
	return nil
}

func (d *dbusNotifier) Close() error {
	var closeErr error
	d.closeOnce.Do(func() {
		d.opMu.Lock()
		d.closed = true
		d.opMu.Unlock()

		closeErr = d.backend.Close()
		close(d.stopCh)
		d.wg.Wait()
	})
	if closeErr != nil {
		return fmt.Errorf("notify: close dbus connection: %w", closeErr)
	}
	return nil
}

func buildDBusHints(n model.Notification) map[string]dbus.Variant {
	hints := map[string]dbus.Variant{
		"urgency":       dbus.MakeVariant(dbusUrgency(n.Kind)),
		"desktop-entry": dbus.MakeVariant(dbusDesktopEntry),
		"category":      dbus.MakeVariant(dbusCategory),
	}
	if n.Silent {
		hints["suppress-sound"] = dbus.MakeVariant(true)
	}
	return hints
}
