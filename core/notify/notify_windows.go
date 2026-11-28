//go:build windows

package notify

import (
	"fmt"
	"log/slog"
	"sync"

	"git.sr.ht/~jackmordaunt/go-toast/v2"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

const windowsAppID = "WhoWrites"

type windowsNotifier struct {
	appID    string
	iconPath string
	log      *slog.Logger

	mu     sync.Mutex
	closed bool
}

// NewSystem returns a Windows toast Notifier backed by go-toast/v2.
//
// go-toast/v2 v2.0.3 does not expose toast Tag/Group replacement or History
// removal, so each Show pushes a new toast and Dismiss is a logged no-op.
func NewSystem(_ string, iconPath string, log *slog.Logger) (Notifier, error) {
	l := loggerOrDiscard(log)
	if err := toast.SetAppData(toast.AppData{
		AppID:    windowsAppID,
		IconPath: iconPath,
	}); err != nil {
		l.Warn("windows toast SetAppData failed; continuing with per-toast AppID", "appId", windowsAppID, "err", err)
	}

	return &windowsNotifier{
		appID:    windowsAppID,
		iconPath: iconPath,
		log:      l,
	}, nil
}

func (w *windowsNotifier) Show(n model.Notification) error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.closed {
		return errClosed
	}

	audio := toast.Default
	if n.Silent {
		audio = toast.Silent
	}

	tn := toast.Notification{
		AppID:    w.appID,
		Title:    n.Title,
		Body:     n.Body,
		Icon:     w.iconPath,
		Audio:    audio,
		Duration: toast.Short,
	}
	if err := tn.Push(); err != nil {
		return fmt.Errorf("notify: windows toast push: %w", err)
	}
	return nil
}

func (w *windowsNotifier) Dismiss(key string) error {
	w.mu.Lock()
	closed := w.closed
	w.mu.Unlock()
	if closed {
		return errClosed
	}
	w.log.Debug("windows toast dismiss unsupported by go-toast/v2; skipping", "key", key)
	return nil
}

func (w *windowsNotifier) Close() error {
	w.mu.Lock()
	defer w.mu.Unlock()
	w.closed = true
	return nil
}
