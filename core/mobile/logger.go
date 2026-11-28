package wwmobile

import (
	"context"
	"fmt"
	"log/slog"
	"strings"
	"sync"
)

type loggerBox struct {
	mu sync.RWMutex
	l  Logger
}

func (b *loggerBox) set(l Logger) {
	b.mu.Lock()
	b.l = l
	b.mu.Unlock()
}

func (b *loggerBox) get() Logger {
	b.mu.RLock()
	l := b.l
	b.mu.RUnlock()
	return l
}

func (b *loggerBox) log(level, msg string) {
	l := b.get()
	if l == nil {
		return
	}
	defer func() {
		_ = recover()
	}()
	l.Log(level, msg)
}

type bridgeLogHandler struct {
	box    *loggerBox
	attrs  []slog.Attr
	groups []string
}

func newBridgeLogHandler(box *loggerBox) *bridgeLogHandler {
	return &bridgeLogHandler{box: box}
}

func (h *bridgeLogHandler) Enabled(_ context.Context, _ slog.Level) bool {
	return h.box.get() != nil
}

func (h *bridgeLogHandler) Handle(_ context.Context, r slog.Record) error {
	if h.box.get() == nil {
		return nil
	}

	var sb strings.Builder
	sb.WriteString(r.Message)

	prefix := strings.Join(h.groups, ".")
	writeAttr := func(a slog.Attr) {
		a.Value = a.Value.Resolve()
		if a.Equal(slog.Attr{}) {
			return
		}
		key := a.Key
		if prefix != "" && key != "" {
			key = prefix + "." + key
		}
		sb.WriteByte(' ')
		if key != "" {
			sb.WriteString(key)
			sb.WriteByte('=')
		}
		sb.WriteString(fmt.Sprint(a.Value.Any()))
	}

	for _, a := range h.attrs {
		writeAttr(a)
	}
	r.Attrs(func(a slog.Attr) bool {
		writeAttr(a)
		return true
	})

	h.box.log(levelString(r.Level), sb.String())
	return nil
}

func (h *bridgeLogHandler) WithAttrs(attrs []slog.Attr) slog.Handler {
	if len(attrs) == 0 {
		return h
	}
	next := make([]slog.Attr, len(h.attrs), len(h.attrs)+len(attrs))
	copy(next, h.attrs)
	next = append(next, attrs...)
	return &bridgeLogHandler{
		box:    h.box,
		attrs:  next,
		groups: h.groups,
	}
}

func (h *bridgeLogHandler) WithGroup(name string) slog.Handler {
	if name == "" {
		return h
	}
	next := make([]string, len(h.groups), len(h.groups)+1)
	copy(next, h.groups)
	next = append(next, name)
	return &bridgeLogHandler{
		box:    h.box,
		attrs:  h.attrs,
		groups: next,
	}
}

func levelString(level slog.Level) string {
	switch {
	case level < slog.LevelInfo:
		return "debug"
	case level < slog.LevelWarn:
		return "info"
	case level < slog.LevelError:
		return "warn"
	default:
		return "error"
	}
}
