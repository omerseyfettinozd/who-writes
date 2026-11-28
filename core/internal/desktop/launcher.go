package desktop

import (
	"errors"
	"fmt"
	"log/slog"
	"os"
	"os/exec"
	"path/filepath"
	"runtime"
)

// ErrUIBinaryNotFound is returned when the companion desktop UI binary cannot
// be located beside whowritesd or on PATH.
var ErrUIBinaryNotFound = errors.New("desktop: UI binary not found")

// UIBinaryCandidates returns the expected companion UI executable names for goos.
func UIBinaryCandidates(goos string) []string {
	switch goos {
	case "windows":
		return []string{"WhoWrites.exe"}
	default:
		return []string{"WhoWrites", "who-writes"}
	}
}

// FindUIBinary searches for the companion UI binary first in the same directory
// as daemonExe, then on PATH.
func FindUIBinary(
	daemonExe string,
	goos string,
	lookPath func(string) (string, error),
	stat func(string) (os.FileInfo, error),
) (string, error) {
	if lookPath == nil {
		lookPath = exec.LookPath
	}
	if stat == nil {
		stat = os.Stat
	}

	candidates := UIBinaryCandidates(goos)

	if daemonExe != "" {
		dir := filepath.Dir(daemonExe)
		for _, name := range candidates {
			p := filepath.Join(dir, name)
			info, err := stat(p)
			if err == nil && !info.IsDir() {
				return p, nil
			}
		}
	}

	for _, name := range candidates {
		if p, err := lookPath(name); err == nil && p != "" {
			return p, nil
		}
	}

	return "", fmt.Errorf("%w (checked %v)", ErrUIBinaryNotFound, candidates)
}

// LaunchUI locates and starts the companion desktop UI binary detached from the
// daemon process. Missing binaries are logged and returned as ErrUIBinaryNotFound.
func LaunchUI(daemonExe string, log *slog.Logger) error {
	if log == nil {
		log = slog.Default()
	}
	if daemonExe == "" {
		if exe, err := os.Executable(); err == nil {
			daemonExe = exe
		}
	}
	binPath, err := FindUIBinary(daemonExe, runtime.GOOS, exec.LookPath, os.Stat)
	if err != nil {
		log.Warn("companion UI binary not found", "daemonExe", daemonExe, "error", err)
		return err
	}

	cmd := exec.Command(binPath)
	cmd.Stdin = nil
	cmd.Stdout = nil
	cmd.Stderr = nil
	if err := cmd.Start(); err != nil {
		log.Warn("failed to launch companion UI", "path", binPath, "error", err)
		return fmt.Errorf("desktop: start UI binary %s: %w", binPath, err)
	}
	// Reap child process in background so Linux does not retain zombies.
	go func() {
		if waitErr := cmd.Wait(); waitErr != nil {
			log.Debug("companion UI exited", "path", binPath, "error", waitErr)
		}
	}()
	log.Info("launched companion UI", "path", binPath, "pid", cmd.Process.Pid)
	return nil
}
