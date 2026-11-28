package desktop

import (
	"strings"
	"testing"
)

func TestRenderLinuxAutostartDesktop(t *testing.T) {
	plain := RenderLinuxAutostartDesktop("/usr/bin/whowritesd")
	if !strings.Contains(plain, "Exec=/usr/bin/whowritesd --minimized\n") {
		t.Fatalf("unexpected plain desktop entry:\n%s", plain)
	}
	if !strings.Contains(plain, "X-GNOME-Autostart-enabled=true\n") {
		t.Fatalf("missing X-GNOME-Autostart-enabled:\n%s", plain)
	}

	withSpace := RenderLinuxAutostartDesktop("/opt/Who Writes/whowritesd")
	if !strings.Contains(withSpace, `Exec="/opt/Who Writes/whowritesd" --minimized`+"\n") {
		t.Fatalf("expected quoted Exec path, got:\n%s", withSpace)
	}
}

func TestFormatWindowsRunValue(t *testing.T) {
	got := FormatWindowsRunValue(`C:\Program Files\WhoWrites\whowritesd.exe`)
	want := `"C:\Program Files\WhoWrites\whowritesd.exe" --minimized`
	if got != want {
		t.Fatalf("got %q, want %q", got, want)
	}
}
