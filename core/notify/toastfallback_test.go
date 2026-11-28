package notify

import (
	"errors"
	"testing"
)

type stubBackend struct {
	shows, removes, closes int
	showErr                error
}

func (s *stubBackend) Show(string, string, string, *int64) error {
	s.shows++
	return s.showErr
}
func (s *stubBackend) Remove(string, string) error { s.removes++; return nil }
func (s *stubBackend) Close() error                { s.closes++; return nil }

func TestResilientInitFailureUsesFallback(t *testing.T) {
	fb := &stubBackend{}
	r := newResilientToastBackend(nil, fb, nil)
	if err := r.Show("<toast/>", "t", "g", nil); err != nil {
		t.Fatal(err)
	}
	if fb.shows != 1 {
		t.Fatalf("fallback shows = %d, want 1", fb.shows)
	}
}

func TestResilientRuntimeShowFailureSwitchesAndRetries(t *testing.T) {
	primary := &stubBackend{showErr: errors.New("boom")}
	fb := &stubBackend{}
	r := newResilientToastBackend(primary, fb, nil)

	if err := r.Show("<toast/>", "t", "g", nil); err != nil {
		t.Fatalf("first show: %v", err)
	}
	if primary.shows != 1 || fb.shows != 1 || primary.closes != 1 {
		t.Fatalf("primary shows=%d closes=%d fallback shows=%d", primary.shows, primary.closes, fb.shows)
	}
	// Later calls skip the primary entirely.
	primary.showErr = nil
	if err := r.Show("<toast/>", "t", "g", nil); err != nil {
		t.Fatal(err)
	}
	if primary.shows != 1 || fb.shows != 2 {
		t.Fatalf("after switch: primary shows=%d fallback shows=%d", primary.shows, fb.shows)
	}
}

func TestResilientFallbackShowErrorPropagates(t *testing.T) {
	want := errors.New("fallback broke")
	r := newResilientToastBackend(&stubBackend{showErr: errors.New("x")}, &stubBackend{showErr: want}, nil)
	if err := r.Show("<toast/>", "", "", nil); !errors.Is(err, want) {
		t.Fatalf("err = %v, want %v", err, want)
	}
}

func TestResilientDismissNoOpOnFallback(t *testing.T) {
	primary := &stubBackend{}
	fb := &stubBackend{}

	// Primary active: Remove goes to primary.
	r := newResilientToastBackend(primary, fb, nil)
	if err := r.Remove("t", "g"); err != nil || primary.removes != 1 {
		t.Fatalf("err=%v primary removes=%d", err, primary.removes)
	}

	// Init failure: no-op, nothing forwarded.
	r = newResilientToastBackend(nil, fb, nil)
	if err := r.Remove("t", "g"); err != nil || fb.removes != 0 {
		t.Fatalf("err=%v fallback removes=%d", err, fb.removes)
	}

	// After runtime switch: no-op too.
	primary2 := &stubBackend{showErr: errors.New("x")}
	r = newResilientToastBackend(primary2, fb, nil)
	_ = r.Show("<toast/>", "t", "g", nil)
	if err := r.Remove("t", "g"); err != nil || primary2.removes != 0 || fb.removes != 0 {
		t.Fatalf("err=%v removes primary=%d fallback=%d", err, primary2.removes, fb.removes)
	}
}

func TestParseToastContent(t *testing.T) {
	c, err := parseToastContent(`<toast><visual><binding template="ToastGeneric"><image src="x"/><text>T &amp; U</text><text>Body</text></binding></visual><audio silent="true"/></toast>`)
	if err != nil {
		t.Fatal(err)
	}
	if c.Title != "T & U" || c.Body != "Body" || !c.Silent {
		t.Fatalf("got %+v", c)
	}
	c, _ = parseToastContent(`<toast><visual><binding><text>Only</text></binding></visual></toast>`)
	if c.Title != "Only" || c.Body != "" || c.Silent {
		t.Fatalf("got %+v", c)
	}
}
