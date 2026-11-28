//go:build !(linux && !android) && !windows

package desktop

import "context"

type unsupportedTray struct{}

// NewTray returns a no-op tray stub that reports ErrTrayUnavailable on
// non-desktop platforms (such as Android).
func NewTray(TrayOptions) Tray {
	return unsupportedTray{}
}

func (unsupportedTray) Start(context.Context) error { return ErrTrayUnavailable }
func (unsupportedTray) Update(TrayState)            {}
func (unsupportedTray) Close() error                { return nil }
