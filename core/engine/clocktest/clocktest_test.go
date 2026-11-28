package clocktest_test

import (
	"slices"
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/engine/clocktest"
)

func TestFakeOrderAndTieBreak(t *testing.T) {
	t0 := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	clk := clocktest.NewFake(t0)

	var order []string
	var firedAt []time.Time

	clk.AfterFunc(10*time.Second, func() {
		order = append(order, "10s-first")
		firedAt = append(firedAt, clk.Now())
	})
	clk.AfterFunc(5*time.Second, func() {
		order = append(order, "5s")
		firedAt = append(firedAt, clk.Now())
		// Nested timer scheduled inside callback before target.
		clk.AfterFunc(3*time.Second, func() {
			order = append(order, "8s-nested")
			firedAt = append(firedAt, clk.Now())
		})
	})
	clk.AfterFunc(10*time.Second, func() {
		order = append(order, "10s-second")
		firedAt = append(firedAt, clk.Now())
	})
	clk.AfterFunc(15*time.Second, func() {
		order = append(order, "15s")
		firedAt = append(firedAt, clk.Now())
	})

	clk.Advance(12 * time.Second)

	wantOrder := []string{"5s", "8s-nested", "10s-first", "10s-second"}
	if !slices.Equal(order, wantOrder) {
		t.Fatalf("order = %v, want %v", order, wantOrder)
	}
	wantTimes := []time.Time{
		t0.Add(5 * time.Second),
		t0.Add(8 * time.Second),
		t0.Add(10 * time.Second),
		t0.Add(10 * time.Second),
	}
	for i := range wantTimes {
		if !firedAt[i].Equal(wantTimes[i]) {
			t.Errorf("firedAt[%d] = %v, want %v", i, firedAt[i], wantTimes[i])
		}
	}
	if !clk.Now().Equal(t0.Add(12 * time.Second)) {
		t.Fatalf("Now() = %v, want %v", clk.Now(), t0.Add(12*time.Second))
	}
	if got := clk.Pending(); got != 1 {
		t.Fatalf("Pending() = %d, want 1", got)
	}

	clk.Advance(3 * time.Second)
	if len(order) != 5 || order[4] != "15s" {
		t.Fatalf("expected 15s timer to fire, got %v", order)
	}
	if got := clk.Pending(); got != 0 {
		t.Fatalf("Pending() = %d, want 0", got)
	}
}

func TestFakeStop(t *testing.T) {
	t0 := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	clk := clocktest.NewFake(t0)

	fired := false
	tm := clk.AfterFunc(5*time.Second, func() { fired = true })
	if !tm.Stop() {
		t.Fatal("first Stop() = false, want true")
	}
	if tm.Stop() {
		t.Fatal("second Stop() = true, want false")
	}
	clk.Advance(10 * time.Second)
	if fired {
		t.Fatal("stopped timer fired")
	}

	tm2 := clk.AfterFunc(2*time.Second, func() { fired = true })
	clk.Advance(2 * time.Second)
	if !fired {
		t.Fatal("active timer did not fire")
	}
	if tm2.Stop() {
		t.Fatal("Stop() after fire = true, want false")
	}
}

func TestFakeConcurrentSafe(t *testing.T) {
	t0 := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	clk := clocktest.NewFake(t0)

	var wg sync.WaitGroup
	for range 8 {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for range 50 {
				_ = clk.Now()
				tm := clk.AfterFunc(time.Second, func() {})
				tm.Stop()
			}
		}()
	}
	for range 20 {
		clk.Advance(100 * time.Millisecond)
	}
	wg.Wait()
}
