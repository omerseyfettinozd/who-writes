//go:build windows

package desktop

import (
	"errors"
	"fmt"

	"golang.org/x/sys/windows/registry"
)

type windowsAutostartManager struct{}

// NewAutostartManager returns the Windows HKCU\...\Run autostart manager.
func NewAutostartManager() AutostartManager {
	return windowsAutostartManager{}
}

func (windowsAutostartManager) Install(execPath string) error {
	if execPath == "" {
		return fmt.Errorf("desktop: autostart executable path is required")
	}
	k, _, err := registry.CreateKey(registry.CURRENT_USER, windowsRunKeyPath, registry.SET_VALUE)
	if err != nil {
		return fmt.Errorf("desktop: open HKCU\\%s: %w", windowsRunKeyPath, err)
	}
	defer func() { _ = k.Close() }()

	val := FormatWindowsRunValue(execPath)
	if err := k.SetStringValue(windowsRunValueName, val); err != nil {
		return fmt.Errorf("desktop: set autostart registry value %q: %w", windowsRunValueName, err)
	}
	return nil
}

func (windowsAutostartManager) Uninstall() error {
	k, err := registry.OpenKey(registry.CURRENT_USER, windowsRunKeyPath, registry.SET_VALUE)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return nil
		}
		return fmt.Errorf("desktop: open HKCU\\%s: %w", windowsRunKeyPath, err)
	}
	defer func() { _ = k.Close() }()

	if err := k.DeleteValue(windowsRunValueName); err != nil && !errors.Is(err, registry.ErrNotExist) {
		return fmt.Errorf("desktop: delete autostart registry value %q: %w", windowsRunValueName, err)
	}
	return nil
}

func (windowsAutostartManager) IsInstalled() (bool, error) {
	k, err := registry.OpenKey(registry.CURRENT_USER, windowsRunKeyPath, registry.QUERY_VALUE)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, nil
		}
		return false, fmt.Errorf("desktop: query HKCU\\%s: %w", windowsRunKeyPath, err)
	}
	defer func() { _ = k.Close() }()

	val, _, err := k.GetStringValue(windowsRunValueName)
	if err != nil {
		if errors.Is(err, registry.ErrNotExist) {
			return false, nil
		}
		return false, fmt.Errorf("desktop: read autostart registry value %q: %w", windowsRunValueName, err)
	}
	return val != "", nil
}
