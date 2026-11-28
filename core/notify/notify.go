// Package notify formats user-facing notifications and dispatches them to
// platform backends (Linux D-Bus, Windows toast, mobile callback, or no-op).
package notify

import (
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	// MethodShow is the JSON-RPC event method emitted by CallbackNotifier on Show.
	MethodShow = "notify.show"
	// MethodDismiss is the JSON-RPC event method emitted by CallbackNotifier on Dismiss.
	MethodDismiss = "notify.dismiss"
)

var errClosed = errors.New("notify: notifier closed")

// Notifier displays and dismisses notifications grouped by Notification.Key.
type Notifier interface {
	Show(n model.Notification) error
	Dismiss(key string) error
	Close() error
}

// NewNoop returns a Notifier that discards all operations.
func NewNoop() Notifier {
	return noopNotifier{}
}

type noopNotifier struct{}

func (noopNotifier) Show(model.Notification) error { return nil }
func (noopNotifier) Dismiss(string) error          { return nil }
func (noopNotifier) Close() error                  { return nil }

// CallbackFunc receives notification events serialized as JSON.
// Method is either "notify.show" or "notify.dismiss".
type CallbackFunc func(method string, payload []byte)

// NewCallback returns a Notifier that encodes notifications as JSON and passes
// them to f. Used on mobile where the host UI displays native notifications.
func NewCallback(f CallbackFunc) Notifier {
	return &callbackNotifier{fn: f}
}

type callbackNotifier struct {
	fn CallbackFunc
}

type dismissPayload struct {
	Key string `json:"key"`
}

func (c *callbackNotifier) Show(n model.Notification) error {
	if c.fn == nil {
		return nil
	}
	payload, err := json.Marshal(n)
	if err != nil {
		return fmt.Errorf("notify: marshal show payload: %w", err)
	}
	c.fn(MethodShow, payload)
	return nil
}

func (c *callbackNotifier) Dismiss(key string) error {
	if c.fn == nil {
		return nil
	}
	payload, err := json.Marshal(dismissPayload{Key: key})
	if err != nil {
		return fmt.Errorf("notify: marshal dismiss payload: %w", err)
	}
	c.fn(MethodDismiss, payload)
	return nil
}

func (c *callbackNotifier) Close() error { return nil }

func loggerOrDiscard(log *slog.Logger) *slog.Logger {
	if log != nil {
		return log
	}
	return slog.New(slog.DiscardHandler)
}
