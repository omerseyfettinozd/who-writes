//go:build linux && !android

package desktop

import (
	"testing"

	"github.com/godbus/dbus/v5"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

func TestLinuxTrayMenuLayoutAndClicks(t *testing.T) {
	openCh := make(chan struct{}, 1)
	pauseCh := make(chan struct{}, 1)
	quitCh := make(chan struct{}, 1)

	tr := NewTray(TrayOptions{
		InitialState: TrayState{Conn: model.ConnUnpaired, Paused: false},
		Callbacks: TrayCallbacks{
			OnOpenUI:      func() { openCh <- struct{}{} },
			OnTogglePause: func() { pauseCh <- struct{}{} },
			OnQuit:        func() { quitCh <- struct{}{} },
		},
	}).(*linuxTray)

	if len(tr.pixmaps) != 2 {
		t.Fatalf("expected 2 SNI pixmaps (32px, 16px), got %d", len(tr.pixmaps))
	}
	if tr.pixmaps[0].Width != 32 || tr.pixmaps[0].Height != 32 || len(tr.pixmaps[0].Data) != 32*32*4 {
		t.Fatalf("unexpected 32px pixmap: %dx%d len=%d", tr.pixmaps[0].Width, tr.pixmaps[0].Height, len(tr.pixmaps[0].Data))
	}
	if tr.pixmaps[1].Width != 16 || tr.pixmaps[1].Height != 16 || len(tr.pixmaps[1].Data) != 16*16*4 {
		t.Fatalf("unexpected 16px pixmap: %dx%d len=%d", tr.pixmaps[1].Width, tr.pixmaps[1].Height, len(tr.pixmaps[1].Data))
	}

	menu := &dbusMenuHandler{tray: tr}
	rev, root, dbusErr := menu.GetLayout(0, -1, nil)
	if dbusErr != nil {
		t.Fatalf("GetLayout error: %v", dbusErr)
	}
	if rev != 1 || len(root.Children) != 6 {
		t.Fatalf("got rev=%d children=%d, want rev=1 children=6", rev, len(root.Children))
	}

	// Verify status item is disabled and initial labels match.
	statusProps, ok := tr.itemProps(menuIDStatus)
	if !ok {
		t.Fatal("missing status item props")
	}
	if enabled, _ := statusProps["enabled"].Value().(bool); enabled {
		t.Fatal("status item must be disabled")
	}
	if lbl, _ := statusProps["label"].Value().(string); lbl != LabelStatusOff {
		t.Fatalf("status label = %q, want %q", lbl, LabelStatusOff)
	}

	// Update state and confirm menu reflects paused + connected.
	tr.Update(TrayState{Conn: model.ConnConnected, Paused: true})
	rev2, _, _ := menu.GetLayout(0, -1, nil)
	if rev2 != 2 {
		t.Fatalf("expected rev=2 after Update, got %d", rev2)
	}
	pauseProp, _ := menu.GetProperty(menuIDPause, "label")
	if pauseProp.Value() != LabelResume {
		t.Fatalf("pause label = %v, want %q", pauseProp.Value(), LabelResume)
	}
	statusProp, _ := menu.GetProperty(menuIDStatus, "label")
	if statusProp.Value() != LabelStatusLive {
		t.Fatalf("status label = %v, want %q", statusProp.Value(), LabelStatusLive)
	}

	// Trigger clicks via Event and SNI Activate.
	_ = menu.Event(menuIDOpen, "clicked", dbus.MakeVariant(""), 0)
	<-openCh

	sni := &sniHandler{tray: tr}
	_ = sni.Activate(0, 0)
	<-openCh

	_ = menu.Event(menuIDPause, "clicked", dbus.MakeVariant(""), 0)
	<-pauseCh

	_, _ = menu.EventGroup([]dbusMenuEventEntry{{ID: menuIDQuit, EventID: "clicked"}})
	<-quitCh

	if err := tr.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
}
