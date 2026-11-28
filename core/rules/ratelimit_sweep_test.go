package rules

import (
	"fmt"
	"testing"
	"time"
)

func TestRateLimiterSweepsExpiredSenders(t *testing.T) {
	l := NewRateLimiter()
	t0 := time.Date(2026, 1, 1, 12, 0, 0, 0, time.UTC)
	for i := 0; i < 100; i++ {
		l.Allow(fmt.Sprintf("old-%d", i), t0, 5)
	}
	// Much later, a single active sender triggers sweeps via call volume.
	later := t0.Add(time.Hour)
	for i := 0; i < sweepEvery+1; i++ {
		l.Allow("active", later, 1000)
	}
	l.mu.Lock()
	defer l.mu.Unlock()
	if n := len(l.history); n != 1 {
		t.Fatalf("history size = %d, want 1 (expired senders swept)", n)
	}
	if _, ok := l.history["active"]; !ok {
		t.Fatal("active sender must be kept")
	}
}
