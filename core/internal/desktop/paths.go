// Package desktop implements desktop daemon support primitives: platform data
// directories, rotating file logging, single-instance locking, OS autostart,
// companion UI launching, and native system tray integration.
package desktop

import (
	"fmt"
	"os"
	"path/filepath"
	"runtime"

	"github.com/omerseyfettinozd/who-writes/core/internal/desktop/assets"
)

// DefaultDataDir returns the platform data directory per docs/ARCHITECTURE.md §3.2:
//   - Linux:   $XDG_DATA_HOME/who-writes (fallback: ~/.local/share/who-writes)
//   - Windows: %APPDATA%\WhoWrites
func DefaultDataDir() (string, error) {
	return defaultDataDirWith(runtime.GOOS, os.Getenv, os.UserHomeDir, os.UserConfigDir)
}

func defaultDataDirWith(
	goos string,
	getenv func(string) string,
	userHome func() (string, error),
	userConfig func() (string, error),
) (string, error) {
	switch goos {
	case "windows":
		if appData := getenv("APPDATA"); appData != "" {
			return filepath.Join(appData, "WhoWrites"), nil
		}
		cfg, err := userConfig()
		if err != nil {
			return "", fmt.Errorf("desktop: resolve windows data dir: %w", err)
		}
		return filepath.Join(cfg, "WhoWrites"), nil

	case "linux":
		if xdg := getenv("XDG_DATA_HOME"); xdg != "" && filepath.IsAbs(xdg) {
			return filepath.Join(xdg, "who-writes"), nil
		}
		home, err := userHome()
		if err != nil {
			return "", fmt.Errorf("desktop: resolve linux home dir: %w", err)
		}
		return filepath.Join(home, ".local", "share", "who-writes"), nil

	default:
		cfg, err := userConfig()
		if err != nil {
			return "", fmt.Errorf("desktop: resolve data dir: %w", err)
		}
		return filepath.Join(cfg, "who-writes"), nil
	}
}

// EnsureIconFile materializes the embedded 256px PNG icon into <dataDir>/icon.png
// so OS notification backends (Linux D-Bus and Windows WinRT toasts) can reference
// it by path.
func EnsureIconFile(dataDir string) (string, error) {
	if dataDir == "" {
		return "", fmt.Errorf("desktop: dataDir is required for icon file")
	}
	if err := os.MkdirAll(dataDir, 0o700); err != nil {
		return "", fmt.Errorf("desktop: create data dir for icon: %w", err)
	}
	iconPath := filepath.Join(dataDir, "icon.png")
	if err := writeFileIfDifferent(iconPath, assets.Icon256PNG, 0o600); err != nil {
		return "", fmt.Errorf("desktop: write icon file: %w", err)
	}
	return iconPath, nil
}

// EnsureTrayICOFile materializes the embedded multi-size ICO into <dataDir>/tray.ico
// for Windows Shell_NotifyIconW.
func EnsureTrayICOFile(dataDir string) (string, error) {
	if dataDir == "" {
		return "", fmt.Errorf("desktop: dataDir is required for tray icon")
	}
	if err := os.MkdirAll(dataDir, 0o700); err != nil {
		return "", fmt.Errorf("desktop: create data dir for tray icon: %w", err)
	}
	icoPath := filepath.Join(dataDir, "tray.ico")
	if err := writeFileIfDifferent(icoPath, assets.IconICO, 0o600); err != nil {
		return "", fmt.Errorf("desktop: write tray ico: %w", err)
	}
	return icoPath, nil
}

func writeFileIfDifferent(path string, want []byte, perm os.FileMode) error {
	if existing, err := os.ReadFile(path); err == nil && len(existing) == len(want) {
		same := true
		for i := range want {
			if existing[i] != want[i] {
				same = false
				break
			}
		}
		if same {
			return nil
		}
	}
	return os.WriteFile(path, want, perm)
}
