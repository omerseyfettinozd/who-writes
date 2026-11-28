// Package clocktest provides a deterministic fake engine.Clock for unit tests.
package clocktest

import (
	"sync"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/engine"
)

type fakeTimer struct {
	clock   *Fake
	when    time.Time
	seq     uint64
	fn      func()
	stopped bool
	fired   bool
}

func (t *fakeTimer) Stop() bool {
	t.clock.mu.Lock()
	defer t.clock.mu.Unlock()
	if t.stopped || t.fired {
		return false
	}
	t.stopped = true
	return true
}

// Fake is a manually driven implementation of engine.Clock.
type Fake struct {
	mu      sync.Mutex
	now     time.Time
	nextSeq uint64
	timers  []*fakeTimer
}

// NewFake creates a Fake clock anchored at start.
func NewFake(start time.Time) *Fake {
	return &Fake{now: start}
}

// Now returns the fake clock's current time.
func (f *Fake) Now() time.Time {
	f.mu.Lock()
	defer f.mu.Unlock()
	return f.now
}

// AfterFunc schedules fn to run when the fake clock advances by d.
func (f *Fake) AfterFunc(d time.Duration, fn func()) engine.Timer {
	f.mu.Lock()
	defer f.mu.Unlock()
	if d < 0 {
		d = 0
	}
	f.nextSeq++
	t := &fakeTimer{
		clock: f,
		when:  f.now.Add(d),
		seq:   f.nextSeq,
		fn:    fn,
	}
	f.timers = append(f.timers, t)
	return t
}

// Advance moves the fake clock forward by d and fires all due timers in
// chronological order (ties broken by scheduling order). Timers scheduled by
// callbacks that fall within the target time are also fired.
func (f *Fake) Advance(d time.Duration) {
	if d < 0 {
		return
	}
	f.mu.Lock()
	target := f.now.Add(d)
	for {
		nextIdx := -1
		var next *fakeTimer
		for i, t := range f.timers {
			if t.stopped || t.fired {
				continue
			}
			if t.when.After(target) {
				continue
			}
			if next == nil || t.when.Before(next.when) || (t.when.Equal(next.when) && t.seq < next.seq) {
				next = t
				nextIdx = i
			}
		}
		if next == nil {
			f.now = target
			f.compactLocked()
			f.mu.Unlock()
			return
		}
		next.fired = true
		f.now = next.when
		f.timers[nextIdx] = f.timers[len(f.timers)-1]
		f.timers[len(f.timers)-1] = nil
		f.timers = f.timers[:len(f.timers)-1]
		fn := next.fn
		f.mu.Unlock()

		fn()

		f.mu.Lock()
	}
}

// Pending returns the number of active (unfired, unstopped) timers.
func (f *Fake) Pending() int {
	f.mu.Lock()
	defer f.mu.Unlock()
	n := 0
	for _, t := range f.timers {
		if !t.stopped && !t.fired {
			n++
		}
	}
	return n
}

func (f *Fake) compactLocked() {
	kept := f.timers[:0]
	for _, t := range f.timers {
		if !t.stopped && !t.fired {
			kept = append(kept, t)
		}
	}
	for i := len(kept); i < len(f.timers); i++ {
		f.timers[i] = nil
	}
	f.timers = kept
}
