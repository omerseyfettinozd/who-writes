package rules

import (
	"sync"
	"time"
)

const (
	rateLimitWindow = 10 * time.Minute
	// sweepEvery is how many Allow calls pass between full sweeps of expired senders.
	sweepEvery = 256
)

// RateLimiter enforces a sliding 10-minute per-sender notification cap.
// It is safe for concurrent use.
type RateLimiter struct {
	mu      sync.Mutex
	history map[string][]time.Time
	calls   int
}

// NewRateLimiter constructs an empty RateLimiter.
func NewRateLimiter() *RateLimiter {
	return &RateLimiter{
		history: make(map[string][]time.Time),
	}
}

// Allow reports whether senderID may emit a new notification at now given a
// cap of limit notifications in the sliding 10-minute window. When allowed,
// now is recorded; when denied, no quota is consumed. A limit <= 0 disables
// rate limiting and always returns true.
func (l *RateLimiter) Allow(senderID string, now time.Time, limit int) bool {
	if limit <= 0 {
		return true
	}

	cutoff := now.Add(-rateLimitWindow)

	l.mu.Lock()
	defer l.mu.Unlock()

	l.calls++
	if l.calls >= sweepEvery {
		l.calls = 0
		l.sweepLocked(cutoff)
	}

	prev := l.history[senderID]
	kept := prev[:0]
	for _, ts := range prev {
		if ts.After(cutoff) {
			kept = append(kept, ts)
		}
	}

	if len(kept) >= limit {
		l.storePrunedLocked(senderID, kept, limit)
		return false
	}

	kept = append(kept, now)
	l.storePrunedLocked(senderID, kept, limit)
	return true
}

func (l *RateLimiter) storePrunedLocked(senderID string, kept []time.Time, limit int) {
	if len(kept) == 0 {
		delete(l.history, senderID)
		return
	}
	// Compact backing array if it grew far beyond the active limit.
	if cap(kept) > limit*4 && cap(kept) > 16 {
		compacted := make([]time.Time, len(kept), max(limit, len(kept)))
		copy(compacted, kept)
		kept = compacted
	}
	l.history[senderID] = kept
}

// sweepLocked drops senders whose newest entry is outside the window.
func (l *RateLimiter) sweepLocked(cutoff time.Time) {
	for id, h := range l.history {
		if len(h) == 0 || !h[len(h)-1].After(cutoff) {
			delete(l.history, id)
		}
	}
}
