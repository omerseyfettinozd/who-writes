package desktop

import (
	"errors"
	"os"
	"path/filepath"
	"testing"
)

func TestFindUIBinaryPrefersSiblingOverPath(t *testing.T) {
	dir := t.TempDir()
	daemonExe := filepath.Join(dir, "whowritesd")
	uiExe := filepath.Join(dir, "WhoWrites")
	if err := os.WriteFile(uiExe, []byte("bin"), 0o755); err != nil {
		t.Fatalf("write fake UI binary: %v", err)
	}

	got, err := FindUIBinary(daemonExe, "linux", func(name string) (string, error) {
		return "/usr/bin/" + name, nil
	}, os.Stat)
	if err != nil {
		t.Fatalf("FindUIBinary: %v", err)
	}
	if got != uiExe {
		t.Fatalf("got %q, want sibling %q", got, uiExe)
	}
}

func TestFindUIBinaryFallsBackToPathAndWindowsName(t *testing.T) {
	dir := t.TempDir()
	daemonExe := filepath.Join(dir, "whowritesd")

	got, err := FindUIBinary(daemonExe, "linux", func(name string) (string, error) {
		if name == "who-writes" {
			return "/usr/local/bin/who-writes", nil
		}
		return "", errors.New("not found")
	}, os.Stat)
	if err != nil {
		t.Fatalf("FindUIBinary linux fallback: %v", err)
	}
	if got != "/usr/local/bin/who-writes" {
		t.Fatalf("got %q, want /usr/local/bin/who-writes", got)
	}

	gotWin, err := FindUIBinary(filepath.Join(dir, "whowritesd.exe"), "windows", func(name string) (string, error) {
		if name == "WhoWrites.exe" {
			return `C:\Program Files\WhoWrites\WhoWrites.exe`, nil
		}
		return "", errors.New("not found")
	}, os.Stat)
	if err != nil {
		t.Fatalf("FindUIBinary windows: %v", err)
	}
	if gotWin != `C:\Program Files\WhoWrites\WhoWrites.exe` {
		t.Fatalf("got %q", gotWin)
	}

	_, err = FindUIBinary(daemonExe, "linux", func(string) (string, error) {
		return "", errors.New("not found")
	}, os.Stat)
	if !errors.Is(err, ErrUIBinaryNotFound) {
		t.Fatalf("expected ErrUIBinaryNotFound, got %v", err)
	}
}
