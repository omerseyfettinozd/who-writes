//go:build !(linux && !android) && !windows

package notify

import "log/slog"

// NewSystem returns a no-op Notifier on platforms without a desktop backend
// (Android uses NewCallback instead).
func NewSystem(_, _ string, _ *slog.Logger) (Notifier, error) {
	return NewNoop(), nil
}
