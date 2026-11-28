//go:build windows

package notify

import (
	"errors"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

type recordedWinShow struct {
	xml         string
	tag         string
	group       string
	expireTicks *int64
}

type recordedWinRemove struct {
	tag   string
	group string
}

type fakeWindowsToastBackend struct {
	mu        sync.Mutex
	shows     []recordedWinShow
	removes   []recordedWinRemove
	showErr   error
	removeErr error
	closeErr  error
	closed    bool
}

func (f *fakeWindowsToastBackend) Show(xmlContent, tag, group string, expireUniversalTime *int64) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.showErr != nil {
		return f.showErr
	}
	var expCopy *int64
	if expireUniversalTime != nil {
		v := *expireUniversalTime
		expCopy = &v
	}
	f.shows = append(f.shows, recordedWinShow{
		xml:         xmlContent,
		tag:         tag,
		group:       group,
		expireTicks: expCopy,
	})
	return nil
}

func (f *fakeWindowsToastBackend) Remove(tag, group string) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.removeErr != nil {
		return f.removeErr
	}
	f.removes = append(f.removes, recordedWinRemove{tag: tag, group: group})
	return nil
}

func (f *fakeWindowsToastBackend) Close() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.closed = true
	return f.closeErr
}

func TestWindowsNotifierLifecycle(t *testing.T) {
	now := time.Date(2026, 11, 28, 21, 42, 0, 0, time.UTC)
	backend := &fakeWindowsToastBackend{}
	n := newWindowsNotifier(windowsAppID, `C:\WhoWrites\icon.png`, nil, backend, func() time.Time { return now })

	// 1. Typing toast sets Tag, Group, and 30s expiration.
	err := n.Show(model.Notification{
		Key:    "chat1|sender1",
		Kind:   model.KindTyping,
		Title:  "✍️ Mehmet yazıyor…",
		Body:   "Şu an sana yazıyor",
		Silent: false,
	})
	if err != nil {
		t.Fatalf("Show typing: %v", err)
	}

	// 2. Ghost toast for same key reuses exact same Tag/Group, silent audio, no expiration.
	err = n.Show(model.Notification{
		Key:    "chat1|sender1",
		Kind:   model.KindGhost,
		Title:  "👀 Mehmet yazdı ama göndermedi",
		Body:   "14 sn yazdı · 21:42",
		Silent: true,
	})
	if err != nil {
		t.Fatalf("Show ghost: %v", err)
	}

	if len(backend.shows) != 2 {
		t.Fatalf("len(shows) = %d, want 2", len(backend.shows))
	}

	first := backend.shows[0]
	wantTag := toastTag("chat1|sender1")
	if first.tag != wantTag || first.group != windowsToastGroup {
		t.Errorf("first tag/group = (%q, %q), want (%q, %q)", first.tag, first.group, wantTag, windowsToastGroup)
	}
	wantExp := timeToWinRTDateTime(now.Add(30 * time.Second))
	if first.expireTicks == nil || *first.expireTicks != wantExp {
		t.Errorf("first expireTicks = %v, want %d", first.expireTicks, wantExp)
	}
	if strings.Contains(first.xml, `silent="true"`) {
		t.Errorf("first xml unexpectedly silent: %s", first.xml)
	}

	second := backend.shows[1]
	if second.tag != wantTag || second.group != windowsToastGroup {
		t.Errorf("second tag/group = (%q, %q), want (%q, %q)", second.tag, second.group, wantTag, windowsToastGroup)
	}
	if second.expireTicks != nil {
		t.Errorf("second expireTicks = %d, want nil", *second.expireTicks)
	}
	if !strings.Contains(second.xml, `<audio silent="true"/>`) {
		t.Errorf("second xml missing silent audio: %s", second.xml)
	}

	// 3. Dismiss removes by hashed tag + group.
	if err := n.Dismiss("chat1|sender1"); err != nil {
		t.Fatalf("Dismiss: %v", err)
	}
	if len(backend.removes) != 1 || backend.removes[0].tag != wantTag || backend.removes[0].group != windowsToastGroup {
		t.Fatalf("removes = %+v, want [{tag:%q group:%q}]", backend.removes, wantTag, windowsToastGroup)
	}

	// 4. Dismissing empty key is a safe no-op.
	if err := n.Dismiss(""); err != nil {
		t.Fatalf("Dismiss empty: %v", err)
	}
	if len(backend.removes) != 1 {
		t.Fatalf("removes after empty dismiss = %d, want 1", len(backend.removes))
	}

	// 5. Close is idempotent and rejects subsequent calls with errClosed.
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
	if err := n.Close(); err != nil {
		t.Fatalf("second Close: %v", err)
	}
	if !backend.closed {
		t.Errorf("backend.closed = false, want true")
	}
	if !errors.Is(n.Show(model.Notification{Key: "k"}), errClosed) {
		t.Errorf("Show after Close should return errClosed")
	}
	if !errors.Is(n.Dismiss("k"), errClosed) {
		t.Errorf("Dismiss after Close should return errClosed")
	}
}

func TestWindowsNotifierErrorsWrapped(t *testing.T) {
	wantErr := errors.New("winrt failure")
	backend := &fakeWindowsToastBackend{showErr: wantErr, removeErr: wantErr}
	n := newWindowsNotifier(windowsAppID, "", nil, backend, time.Now)
	defer func() { _ = n.Close() }()

	if err := n.Show(model.Notification{Key: "k1", Kind: model.KindTyping}); !errors.Is(err, wantErr) {
		t.Fatalf("Show err = %v, want wrapped %v", err, wantErr)
	}
	if err := n.Dismiss("k1"); !errors.Is(err, wantErr) {
		t.Fatalf("Dismiss err = %v, want wrapped %v", err, wantErr)
	}
}

func TestWindowsNotifierConcurrent(t *testing.T) {
	backend := &fakeWindowsToastBackend{}
	n := newWindowsNotifier(windowsAppID, "", nil, backend, time.Now)

	var wg sync.WaitGroup
	for g := 0; g < 6; g++ {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for i := 0; i < 50; i++ {
				_ = n.Show(model.Notification{Key: "chat|sender", Kind: model.KindTyping, Title: "Test"})
				if i%3 == 0 {
					_ = n.Dismiss("chat|sender")
				}
			}
		}()
	}
	wg.Wait()
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
}
