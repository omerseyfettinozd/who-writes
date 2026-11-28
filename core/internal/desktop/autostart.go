package desktop

import (
	"fmt"
	"os"
	"strings"
)

const (
	linuxAutostartFileName = "who-writes.desktop"
	windowsRunKeyPath      = `Software\Microsoft\Windows\CurrentVersion\Run`
	windowsRunValueName    = "WhoWrites"
)

// AutostartManager installs or removes the OS login-autostart entry for whowritesd.
type AutostartManager interface {
	Install(execPath string) error
	Uninstall() error
	IsInstalled() (bool, error)
}

// ApplyAutostart enables or disables login autostart using mgr. If execPath is
// empty and enabled is true, os.Executable() is used.
func ApplyAutostart(mgr AutostartManager, enabled bool, execPath string) error {
	if mgr == nil {
		return fmt.Errorf("desktop: autostart manager is required")
	}
	if !enabled {
		return mgr.Uninstall()
	}
	if execPath == "" {
		exe, err := os.Executable()
		if err != nil {
			return fmt.Errorf("desktop: resolve executable path for autostart: %w", err)
		}
		execPath = exe
	}
	return mgr.Install(execPath)
}

// RenderLinuxAutostartDesktop produces the XDG autostart .desktop entry for execPath.
func RenderLinuxAutostartDesktop(execPath string) string {
	quoted := quoteDesktopExecArg(execPath)
	return fmt.Sprintf(`[Desktop Entry]
Type=Application
Version=1.0
Name=Who Writes
Comment=WhatsApp typing monitor background daemon
Comment[tr]=WhatsApp yazma takipçisi arka plan servisi
Exec=%s --minimized
Icon=who-writes
Terminal=false
Categories=Network;InstantMessaging;Utility;
X-GNOME-Autostart-enabled=true
StartupNotify=false
`, quoted)
}

// quoteDesktopExecArg quotes an argument according to the Freedesktop Desktop
// Entry Specification Exec quoting rules.
func quoteDesktopExecArg(arg string) string {
	const reserved = " \t\n\"'\\><~|&;$*?#()`"
	if !strings.ContainsAny(arg, reserved) {
		return arg
	}
	var b strings.Builder
	b.Grow(len(arg) + 4)
	b.WriteByte('"')
	for _, r := range arg {
		switch r {
		case '"', '`', '$', '\\':
			b.WriteByte('\\')
		}
		b.WriteRune(r)
	}
	b.WriteByte('"')
	return b.String()
}

// FormatWindowsRunValue formats the HKCU\...\Run registry string value:
// "<exe path>" --minimized
func FormatWindowsRunValue(execPath string) string {
	clean := strings.Trim(execPath, `"`)
	return `"` + clean + `" --minimized`
}
