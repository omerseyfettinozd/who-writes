package desktop

import (
	"os"
	"path/filepath"
	"testing"
)

func TestDefaultDataDir(t *testing.T) {
	t.Run("linux XDG_DATA_HOME", func(t *testing.T) {
		got, err := defaultDataDirWith(
			"linux",
			func(k string) string {
				if k == "XDG_DATA_HOME" {
					return "/custom/data"
				}
				return ""
			},
			func() (string, error) { return "/home/alice", nil },
			func() (string, error) { return "/home/alice/.config", nil },
		)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		want := filepath.Join("/custom/data", "who-writes")
		if got != want {
			t.Fatalf("got %q, want %q", got, want)
		}
	})

	t.Run("linux fallback home", func(t *testing.T) {
		got, err := defaultDataDirWith(
			"linux",
			func(string) string { return "relative/ignored" },
			func() (string, error) { return "/home/alice", nil },
			func() (string, error) { return "/home/alice/.config", nil },
		)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		want := filepath.Join("/home/alice", ".local", "share", "who-writes")
		if got != want {
			t.Fatalf("got %q, want %q", got, want)
		}
	})

	t.Run("windows APPDATA", func(t *testing.T) {
		got, err := defaultDataDirWith(
			"windows",
			func(k string) string {
				if k == "APPDATA" {
					return `C:\Users\alice\AppData\Roaming`
				}
				return ""
			},
			func() (string, error) { return `C:\Users\alice`, nil },
			func() (string, error) { return `C:\Users\alice\AppData\Roaming`, nil },
		)
		if err != nil {
			t.Fatalf("unexpected error: %v", err)
		}
		want := filepath.Join(`C:\Users\alice\AppData\Roaming`, "WhoWrites")
		if got != want {
			t.Fatalf("got %q, want %q", got, want)
		}
	})
}

func TestEnsureIconFiles(t *testing.T) {
	dir := t.TempDir()

	pngPath, err := EnsureIconFile(dir)
	if err != nil {
		t.Fatalf("EnsureIconFile: %v", err)
	}
	info, err := os.Stat(pngPath)
	if err != nil || info.Size() == 0 {
		t.Fatalf("icon.png missing or empty: err=%v", err)
	}

	// Second call should be idempotent.
	pngPath2, err := EnsureIconFile(dir)
	if err != nil || pngPath2 != pngPath {
		t.Fatalf("second EnsureIconFile: path=%q err=%v", pngPath2, err)
	}

	icoPath, err := EnsureTrayICOFile(dir)
	if err != nil {
		t.Fatalf("EnsureTrayICOFile: %v", err)
	}
	info, err = os.Stat(icoPath)
	if err != nil || info.Size() == 0 {
		t.Fatalf("tray.ico missing or empty: err=%v", err)
	}
}
