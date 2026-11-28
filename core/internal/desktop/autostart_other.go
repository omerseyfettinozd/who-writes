//go:build !(linux && !android) && !windows

package desktop

import "fmt"

type unsupportedAutostartManager struct{}

// NewAutostartManager returns an unsupported stub on non-desktop platforms.
func NewAutostartManager() AutostartManager {
	return unsupportedAutostartManager{}
}

func (unsupportedAutostartManager) Install(string) error {
	return fmt.Errorf("desktop: autostart is not supported on this platform")
}

func (unsupportedAutostartManager) Uninstall() error {
	return fmt.Errorf("desktop: autostart is not supported on this platform")
}

func (unsupportedAutostartManager) IsInstalled() (bool, error) {
	return false, nil
}
