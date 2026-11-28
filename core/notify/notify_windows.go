//go:build windows

package notify

import (
	"fmt"
	"log/slog"
	"runtime"
	"sync"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/notify/internal/winrt"
	"golang.org/x/sys/windows/registry"
)

const appUserModelIDRegistryRoot = `Software\Classes\AppUserModelId\`

type winrtRequest struct {
	fn    func() error
	resCh chan error
}

// winrtToastBackend executes all WinRT calls on a dedicated OS thread
// initialized with RoInitialize(RO_INIT_MULTITHREADED).
type winrtToastBackend struct {
	appID     string
	reqCh     chan winrtRequest
	doneCh    chan struct{}
	closeOnce sync.Once
}

func newWinRTToastBackend(appID string) (*winrtToastBackend, error) {
	b := &winrtToastBackend{
		appID:  appID,
		reqCh:  make(chan winrtRequest),
		doneCh: make(chan struct{}),
	}
	initDone := make(chan error, 1)

	go func() {
		defer close(b.doneCh)
		runtime.LockOSThread()
		defer runtime.UnlockOSThread()

		shouldUninit, err := winrt.RoInitialize(winrt.RoInitMultithreaded)
		initDone <- err
		if err != nil {
			return
		}
		if shouldUninit {
			defer winrt.RoUninitialize()
		}

		for req := range b.reqCh {
			req.resCh <- req.fn()
		}
	}()

	if err := <-initDone; err != nil {
		<-b.doneCh
		return nil, fmt.Errorf("notify: windows winrt init: %w", err)
	}
	return b, nil
}

func (b *winrtToastBackend) do(fn func() error) error {
	resCh := make(chan error, 1)
	b.reqCh <- winrtRequest{fn: fn, resCh: resCh}
	return <-resCh
}

func (b *winrtToastBackend) Show(xmlContent, tag, group string, expireUniversalTime *int64) error {
	return b.do(func() error {
		return winrt.ShowToast(b.appID, xmlContent, tag, group, expireUniversalTime)
	})
}

func (b *winrtToastBackend) Remove(tag, group string) error {
	return b.do(func() error {
		return winrt.RemoveToast(b.appID, tag, group)
	})
}

func (b *winrtToastBackend) Close() error {
	b.closeOnce.Do(func() {
		close(b.reqCh)
		<-b.doneCh
	})
	return nil
}

// registerAppUserModelID registers HKCU\Software\Classes\AppUserModelId\<appID>
// so unpackaged Win32 desktop processes can show, replace, and remove toasts.
func registerAppUserModelID(appID, displayName, iconPath string) error {
	if appID == "" {
		return fmt.Errorf("notify: empty AppUserModelID")
	}
	if displayName == "" {
		displayName = windowsDisplayName
	}

	keyPath := appUserModelIDRegistryRoot + appID
	k, _, err := registry.CreateKey(registry.CURRENT_USER, keyPath, registry.SET_VALUE)
	if err != nil {
		return fmt.Errorf("notify: create registry key HKCU\\%s: %w", keyPath, err)
	}
	defer func() { _ = k.Close() }()

	if err := k.SetStringValue("DisplayName", displayName); err != nil {
		return fmt.Errorf("notify: set DisplayName on HKCU\\%s: %w", keyPath, err)
	}
	if iconPath != "" {
		if err := k.SetStringValue("IconUri", iconPath); err != nil {
			return fmt.Errorf("notify: set IconUri on HKCU\\%s: %w", keyPath, err)
		}
	}
	return nil
}

type windowsNotifier struct {
	appID    string
	iconPath string
	log      *slog.Logger
	backend  windowsToastBackend
	now      func() time.Time

	mu     sync.Mutex
	closed bool
}

// NewSystem returns a Windows toast Notifier backed by pure-Go WinRT COM calls,
// falling back to a show-only go-toast backend if WinRT fails to initialize or
// to show a toast.
// Notifications with the same key replace one another via Tag/Group, typing
// notifications expire after 30 seconds, and Dismiss removes them via
// ToastNotificationManager.History.Remove.
func NewSystem(appName, iconPath string, log *slog.Logger) (Notifier, error) {
	l := loggerOrDiscard(log)

	displayName := appName
	if displayName == "" {
		displayName = windowsDisplayName
	}
	if err := registerAppUserModelID(windowsAppID, displayName, iconPath); err != nil {
		l.Warn("windows AppUserModelID registry registration failed; continuing", "appId", windowsAppID, "err", err)
	}

	fallback := newGoToastBackend(windowsAppID)
	var primary windowsToastBackend
	if wb, err := newWinRTToastBackend(windowsAppID); err != nil {
		l.Warn("windows winrt toast backend unavailable; using go-toast fallback (no replace/dismiss)", "err", err)
	} else {
		primary = wb
	}

	backend := newResilientToastBackend(primary, fallback, l)
	return newWindowsNotifier(windowsAppID, iconPath, l, backend, time.Now), nil
}

func newWindowsNotifier(appID, iconPath string, log *slog.Logger, backend windowsToastBackend, now func() time.Time) *windowsNotifier {
	if now == nil {
		now = time.Now
	}
	return &windowsNotifier{
		appID:    appID,
		iconPath: iconPath,
		log:      loggerOrDiscard(log),
		backend:  backend,
		now:      now,
	}
}

func (w *windowsNotifier) Show(n model.Notification) error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.closed {
		return errClosed
	}

	spec, err := buildToastSpec(n, w.iconPath, w.now())
	if err != nil {
		return err
	}

	var expireTicks *int64
	if spec.ExpireAt != nil {
		ticks := timeToWinRTDateTime(*spec.ExpireAt)
		expireTicks = &ticks
	}

	if err := w.backend.Show(spec.XML, spec.Tag, spec.Group, expireTicks); err != nil {
		return fmt.Errorf("notify: windows toast show: %w", err)
	}
	return nil
}

func (w *windowsNotifier) Dismiss(key string) error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.closed {
		return errClosed
	}

	tag := toastTag(key)
	if tag == "" {
		return nil
	}

	if err := w.backend.Remove(tag, windowsToastGroup); err != nil {
		return fmt.Errorf("notify: windows toast dismiss: %w", err)
	}
	return nil
}

func (w *windowsNotifier) Close() error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.closed {
		return nil
	}
	w.closed = true

	if w.backend != nil {
		if err := w.backend.Close(); err != nil {
			return fmt.Errorf("notify: close windows toast backend: %w", err)
		}
	}
	return nil
}
