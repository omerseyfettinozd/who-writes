package desktop

import (
	"fmt"
	"io"
	"log/slog"
	"os"
	"path/filepath"
	"strings"
	"sync"
)

const (
	// DefaultMaxLogBytes is 2 MiB per log file (ARCHITECTURE §3.2: 5x2 MB).
	DefaultMaxLogBytes int64 = 2 << 20
	// DefaultMaxLogFiles is the total number of retained files including core.log.
	DefaultMaxLogFiles = 5
)

// RotatingWriter is a size-based rotating file writer with no external
// dependencies. It keeps at most maxFiles files (path, path.1 .. path.(N-1)),
// rotating whenever a write would push the current file past maxBytes.
type RotatingWriter struct {
	path     string
	maxBytes int64
	maxFiles int

	mu   sync.Mutex
	file *os.File
	size int64
}

// NewRotatingWriter opens path for appending and prepares size-based rotation.
// maxBytes <= 0 defaults to 2 MiB; maxFiles <= 0 defaults to 5.
func NewRotatingWriter(path string, maxBytes int64, maxFiles int) (*RotatingWriter, error) {
	if path == "" {
		return nil, fmt.Errorf("desktop: log path is required")
	}
	if maxBytes <= 0 {
		maxBytes = DefaultMaxLogBytes
	}
	if maxFiles <= 0 {
		maxFiles = DefaultMaxLogFiles
	}
	if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
		return nil, fmt.Errorf("desktop: create log directory: %w", err)
	}

	w := &RotatingWriter{
		path:     path,
		maxBytes: maxBytes,
		maxFiles: maxFiles,
	}
	if err := w.openCurrent(); err != nil {
		return nil, err
	}
	return w, nil
}

func (w *RotatingWriter) openCurrent() error {
	f, err := os.OpenFile(w.path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o600)
	if err != nil {
		return fmt.Errorf("desktop: open log file: %w", err)
	}
	info, err := f.Stat()
	if err != nil {
		_ = f.Close()
		return fmt.Errorf("desktop: stat log file: %w", err)
	}
	w.file = f
	w.size = info.Size()
	return nil
}

// Write appends p to the active log file, rotating first when the active file
// is non-empty and writing p would exceed maxBytes.
func (w *RotatingWriter) Write(p []byte) (int, error) {
	w.mu.Lock()
	defer w.mu.Unlock()

	if w.file == nil {
		return 0, fmt.Errorf("desktop: log writer closed")
	}
	if w.size > 0 && w.size+int64(len(p)) > w.maxBytes {
		if err := w.rotateLocked(); err != nil {
			return 0, err
		}
	}
	n, err := w.file.Write(p)
	w.size += int64(n)
	if err != nil {
		return n, fmt.Errorf("desktop: write log: %w", err)
	}
	return n, nil
}

func (w *RotatingWriter) rotateLocked() error {
	if w.file != nil {
		if err := w.file.Close(); err != nil {
			return fmt.Errorf("desktop: close log before rotation: %w", err)
		}
		w.file = nil
	}

	// Keep active file + (maxFiles - 1) numbered backups: .1 .. .(maxFiles-1).
	backups := w.maxFiles - 1
	if backups <= 0 {
		_ = os.Remove(w.path)
		return w.openCurrent()
	}

	oldest := fmt.Sprintf("%s.%d", w.path, backups)
	_ = os.Remove(oldest)

	for i := backups - 1; i >= 1; i-- {
		src := fmt.Sprintf("%s.%d", w.path, i)
		dst := fmt.Sprintf("%s.%d", w.path, i+1)
		if _, err := os.Stat(src); err == nil {
			_ = os.Remove(dst)
			if err := os.Rename(src, dst); err != nil {
				return fmt.Errorf("desktop: rotate %s -> %s: %w", src, dst, err)
			}
		}
	}

	firstBackup := fmt.Sprintf("%s.1", w.path)
	_ = os.Remove(firstBackup)
	if err := os.Rename(w.path, firstBackup); err != nil && !os.IsNotExist(err) {
		return fmt.Errorf("desktop: rotate %s -> %s: %w", w.path, firstBackup, err)
	}
	return w.openCurrent()
}

// Close flushes and closes the underlying log file.
func (w *RotatingWriter) Close() error {
	w.mu.Lock()
	defer w.mu.Unlock()
	if w.file == nil {
		return nil
	}
	err := w.file.Close()
	w.file = nil
	if err != nil {
		return fmt.Errorf("desktop: close log file: %w", err)
	}
	return nil
}

// ParseLogLevel parses --log-level values (debug, info, warn, error).
func ParseLogLevel(s string) (slog.Level, error) {
	switch strings.ToLower(strings.TrimSpace(s)) {
	case "", "info":
		return slog.LevelInfo, nil
	case "debug":
		return slog.LevelDebug, nil
	case "warn", "warning":
		return slog.LevelWarn, nil
	case "error":
		return slog.LevelError, nil
	default:
		return slog.LevelInfo, fmt.Errorf("desktop: invalid log level %q (expected debug, info, warn, error)", s)
	}
}

// bestEffortDualWriter writes to primary (returning any error) and mirrors to
// secondary on a best-effort basis so a detached stderr (e.g. Windows -H windowsgui)
// never breaks file logging.
type bestEffortDualWriter struct {
	primary   io.Writer
	secondary io.Writer
}

func (d bestEffortDualWriter) Write(p []byte) (int, error) {
	if d.secondary != nil {
		_, _ = d.secondary.Write(p)
	}
	return d.primary.Write(p)
}

// NewLogger creates an slog.Logger writing to <dataDir>/logs/core.log (5x2 MB
// rotating) and mirroring to stderr.
func NewLogger(dataDir, levelStr string, stderr io.Writer) (*slog.Logger, io.Closer, error) {
	lvl, err := ParseLogLevel(levelStr)
	if err != nil {
		return nil, nil, err
	}
	logPath := filepath.Join(dataDir, "logs", "core.log")
	rot, err := NewRotatingWriter(logPath, DefaultMaxLogBytes, DefaultMaxLogFiles)
	if err != nil {
		return nil, nil, err
	}
	out := bestEffortDualWriter{primary: rot, secondary: stderr}
	logger := slog.New(slog.NewTextHandler(out, &slog.HandlerOptions{Level: lvl}))
	return logger, rot, nil
}
