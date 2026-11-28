package desktop

import (
	"context"
	"errors"
	"log/slog"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// ErrTrayUnavailable is returned when the desktop environment does not provide
// a system tray (for example, Linux without StatusNotifierWatcher).
var ErrTrayUnavailable = errors.New("desktop: system tray unavailable")

// Menu item IDs shared across platform tray implementations.
const (
	menuIDOpen   = 1
	menuIDSep1   = 2
	menuIDPause  = 3
	menuIDStatus = 4
	menuIDSep2   = 5
	menuIDQuit   = 6
)

// Static tray labels.
const (
	TrayTitle       = "Who Writes"
	LabelOpenUI     = "Who Writes'ı aç"
	LabelPauseHour  = "1 saat duraklat"
	LabelResume     = "Devam et"
	LabelStatusLive = "● Dinliyor"
	LabelStatusConn = "● Bağlanıyor"
	LabelStatusOff  = "● Eşleşmemiş"
	LabelQuit       = "Çıkış"
)

// TrayState holds the live status rendered in the system tray menu.
type TrayState struct {
	Conn   string
	Paused bool
}

// TrayCallbacks defines the actions triggered by tray menu interactions.
type TrayCallbacks struct {
	OnOpenUI      func()
	OnTogglePause func()
	OnQuit        func()
}

// TrayOptions configures a platform system tray icon.
type TrayOptions struct {
	DataDir      string
	Log          *slog.Logger
	Callbacks    TrayCallbacks
	InitialState TrayState
}

// Tray is the lifecycle interface for the desktop system tray.
type Tray interface {
	Start(ctx context.Context) error
	Update(state TrayState)
	Close() error
}

// StatusLabel maps a WhatsApp connection state to the disabled tray status label.
func StatusLabel(conn string) string {
	switch conn {
	case model.ConnConnected:
		return LabelStatusLive
	case model.ConnConnecting, model.ConnPairing, model.ConnDisconnected:
		return LabelStatusConn
	default:
		return LabelStatusOff
	}
}

// PauseLabel returns the pause/resume toggle menu label.
func PauseLabel(paused bool) string {
	if paused {
		return LabelResume
	}
	return LabelPauseHour
}

// TooltipText builds the tray hover tooltip for state.
func TooltipText(state TrayState) string {
	if state.Paused {
		return TrayTitle + " — Duraklatıldı"
	}
	return TrayTitle + " — " + StatusLabel(state.Conn)
}
