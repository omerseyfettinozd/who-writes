//go:build linux && !android

package desktop

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestLinuxAutostartInstallUninstall(t *testing.T) {
	dir := t.TempDir()
	mgr := &linuxAutostartManager{
		autostartDir: func() (string, error) {
			return filepath.Join(dir, "autostart"), nil
		},
	}

	installed, err := mgr.IsInstalled()
	if err != nil || installed {
		t.Fatalf("initially installed=(%v, %v), want (false, nil)", installed, err)
	}

	if err := ApplyAutostart(mgr, true, "/usr/local/bin/whowritesd"); err != nil {
		t.Fatalf("Install: %v", err)
	}

	installed, err = mgr.IsInstalled()
	if err != nil || !installed {
		t.Fatalf("after install=(%v, %v), want (true, nil)", installed, err)
	}

	raw, err := os.ReadFile(filepath.Join(dir, "autostart", linuxAutostartFileName))
	if err != nil {
		t.Fatalf("read desktop entry: %v", err)
	}
	if !strings.Contains(string(raw), "Exec=/usr/local/bin/whowritesd --minimized") {
		t.Fatalf("unexpected desktop entry content:\n%s", string(raw))
	}

	if err := ApplyAutostart(mgr, false, ""); err != nil {
		t.Fatalf("Uninstall: %v", err)
	}
	// Idempotent second uninstall.
	if err := ApplyAutostart(mgr, false, ""); err != nil {
		t.Fatalf("second Uninstall: %v", err)
	}
	installed, err = mgr.IsInstalled()
	if err != nil || installed {
		t.Fatalf("after uninstall=(%v, %v), want (false, nil)", installed, err)
	}
}
