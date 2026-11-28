//go:build linux && !android

package desktop

import (
	"errors"
	"fmt"
	"os"
	"path/filepath"
)

type linuxAutostartManager struct {
	autostartDir func() (string, error)
}

// NewAutostartManager returns the Linux XDG autostart manager
// (~/.config/autostart/who-writes.desktop).
func NewAutostartManager() AutostartManager {
	return &linuxAutostartManager{
		autostartDir: defaultLinuxAutostartDir,
	}
}

func defaultLinuxAutostartDir() (string, error) {
	return linuxAutostartDirWith(os.Getenv, os.UserHomeDir)
}

func linuxAutostartDirWith(getenv func(string) string, userHome func() (string, error)) (string, error) {
	if xdg := getenv("XDG_CONFIG_HOME"); xdg != "" && filepath.IsAbs(xdg) {
		return filepath.Join(xdg, "autostart"), nil
	}
	home, err := userHome()
	if err != nil {
		return "", fmt.Errorf("desktop: resolve home dir for autostart: %w", err)
	}
	return filepath.Join(home, ".config", "autostart"), nil
}

func (m *linuxAutostartManager) filePath() (string, error) {
	dir, err := m.autostartDir()
	if err != nil {
		return "", err
	}
	return filepath.Join(dir, linuxAutostartFileName), nil
}

func (m *linuxAutostartManager) Install(execPath string) error {
	if execPath == "" {
		return fmt.Errorf("desktop: autostart executable path is required")
	}
	path, err := m.filePath()
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o755); err != nil {
		return fmt.Errorf("desktop: create autostart directory: %w", err)
	}
	content := RenderLinuxAutostartDesktop(execPath)
	if err := os.WriteFile(path, []byte(content), 0o644); err != nil {
		return fmt.Errorf("desktop: write autostart desktop entry: %w", err)
	}
	return nil
}

func (m *linuxAutostartManager) Uninstall() error {
	path, err := m.filePath()
	if err != nil {
		return err
	}
	if err := os.Remove(path); err != nil && !errors.Is(err, os.ErrNotExist) {
		return fmt.Errorf("desktop: remove autostart desktop entry: %w", err)
	}
	return nil
}

func (m *linuxAutostartManager) IsInstalled() (bool, error) {
	path, err := m.filePath()
	if err != nil {
		return false, err
	}
	_, err = os.Stat(path)
	if err == nil {
		return true, nil
	}
	if errors.Is(err, os.ErrNotExist) {
		return false, nil
	}
	return false, fmt.Errorf("desktop: stat autostart desktop entry: %w", err)
}
