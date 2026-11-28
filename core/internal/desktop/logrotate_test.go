package desktop

import (
	"bytes"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"strings"
	"testing"
)

func TestRotatingWriterRotatesAndCapsBackups(t *testing.T) {
	dir := t.TempDir()
	logPath := filepath.Join(dir, "logs", "core.log")

	w, err := NewRotatingWriter(logPath, 50, 5)
	if err != nil {
		t.Fatalf("NewRotatingWriter: %v", err)
	}
	defer func() { _ = w.Close() }()

	// Write 8 distinct 30-byte records -> triggers multiple rotations.
	for i := 0; i < 8; i++ {
		line := fmt.Sprintf("record-%02d-0123456789012345678\n", i)
		if _, err := w.Write([]byte(line)); err != nil {
			t.Fatalf("Write %d: %v", i, err)
		}
	}

	// Active file + .1 .. .4 (5 total) should exist; .5 must NOT exist.
	for _, name := range []string{
		logPath,
		logPath + ".1",
		logPath + ".2",
		logPath + ".3",
		logPath + ".4",
	} {
		if _, err := os.Stat(name); err != nil {
			t.Fatalf("expected rotated file %s: %v", name, err)
		}
	}
	if _, err := os.Stat(logPath + ".5"); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected %s.5 not to exist, got err=%v", logPath, err)
	}

	active, err := os.ReadFile(logPath)
	if err != nil {
		t.Fatalf("read active log: %v", err)
	}
	if !strings.Contains(string(active), "record-07") {
		t.Fatalf("active log should contain latest record-07, got %q", string(active))
	}
}

type failingWriter struct{}

func (failingWriter) Write([]byte) (int, error) {
	return 0, errors.New("broken stderr")
}

func TestNewLoggerMirrorsStderrAndSurvivesBrokenStderr(t *testing.T) {
	dir := t.TempDir()
	var stderr bytes.Buffer

	logger, closer, err := NewLogger(dir, "debug", &stderr)
	if err != nil {
		t.Fatalf("NewLogger: %v", err)
	}
	logger.Debug("hello debug", "k", "v")
	if err := closer.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}

	if !strings.Contains(stderr.String(), "hello debug") {
		t.Fatalf("expected stderr to contain log line, got %q", stderr.String())
	}
	fileContent, err := os.ReadFile(filepath.Join(dir, "logs", "core.log"))
	if err != nil {
		t.Fatalf("read core.log: %v", err)
	}
	if !strings.Contains(string(fileContent), "hello debug") {
		t.Fatalf("expected core.log to contain log line, got %q", string(fileContent))
	}

	// Broken stderr (like Windows GUI binary with no console) must not break file logging.
	logger2, closer2, err := NewLogger(dir, "info", failingWriter{})
	if err != nil {
		t.Fatalf("NewLogger with failing stderr: %v", err)
	}
	logger2.Info("still persisted")
	_ = closer2.Close()

	fileContent, err = os.ReadFile(filepath.Join(dir, "logs", "core.log"))
	if err != nil {
		t.Fatalf("read core.log: %v", err)
	}
	if !strings.Contains(string(fileContent), "still persisted") {
		t.Fatalf("expected core.log to contain second line, got %q", string(fileContent))
	}
}

func TestParseLogLevel(t *testing.T) {
	cases := map[string]slog.Level{
		"":        slog.LevelInfo,
		"info":    slog.LevelInfo,
		"DEBUG":   slog.LevelDebug,
		"warn":    slog.LevelWarn,
		"warning": slog.LevelWarn,
		"error":   slog.LevelError,
	}
	for in, want := range cases {
		got, err := ParseLogLevel(in)
		if err != nil || got != want {
			t.Fatalf("ParseLogLevel(%q) = (%v, %v), want (%v, nil)", in, got, err, want)
		}
	}
	if _, err := ParseLogLevel("verbose"); err == nil {
		t.Fatal("expected error for invalid log level")
	}
}
