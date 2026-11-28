package desktop

import (
	"testing"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func TestTrayLabels(t *testing.T) {
	statusCases := map[string]string{
		model.ConnConnected:    LabelStatusLive,
		model.ConnConnecting:   LabelStatusConn,
		model.ConnPairing:      LabelStatusConn,
		model.ConnDisconnected: LabelStatusConn,
		model.ConnUnpaired:     LabelStatusOff,
		model.ConnLoggedOut:    LabelStatusOff,
		"":                     LabelStatusOff,
	}
	for conn, want := range statusCases {
		if got := StatusLabel(conn); got != want {
			t.Errorf("StatusLabel(%q) = %q, want %q", conn, got, want)
		}
	}

	if got := PauseLabel(false); got != LabelPauseHour {
		t.Errorf("PauseLabel(false) = %q, want %q", got, LabelPauseHour)
	}
	if got := PauseLabel(true); got != LabelResume {
		t.Errorf("PauseLabel(true) = %q, want %q", got, LabelResume)
	}

	if got := TooltipText(TrayState{Conn: model.ConnConnected, Paused: false}); got != "Who Writes — ● Dinliyor" {
		t.Errorf("TooltipText active = %q", got)
	}
	if got := TooltipText(TrayState{Conn: model.ConnConnected, Paused: true}); got != "Who Writes — Duraklatıldı" {
		t.Errorf("TooltipText paused = %q", got)
	}
}
