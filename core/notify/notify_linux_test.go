//go:build linux && !android

package notify

import (
	"errors"
	"sync"
	"testing"

	"github.com/godbus/dbus/v5"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

type recordedNotify struct {
	appName       string
	replacesID    uint32
	appIcon       string
	summary       string
	body          string
	actions       []string
	hints         map[string]dbus.Variant
	expireTimeout int32
}

type fakeDBusBackend struct {
	mu           sync.Mutex
	nextID       uint32
	notifies     []recordedNotify
	closedIDs    []uint32
	notifyErr    error
	closeNotifEr error
	closed       bool
}

func (f *fakeDBusBackend) Notify(appName string, replacesID uint32, appIcon, summary, body string, actions []string, hints map[string]dbus.Variant, expireTimeout int32) (uint32, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.notifyErr != nil {
		return 0, f.notifyErr
	}
	f.notifies = append(f.notifies, recordedNotify{
		appName:       appName,
		replacesID:    replacesID,
		appIcon:       appIcon,
		summary:       summary,
		body:          body,
		actions:       actions,
		hints:         hints,
		expireTimeout: expireTimeout,
	})
	if replacesID != 0 {
		return replacesID, nil
	}
	f.nextID++
	return f.nextID, nil
}

func (f *fakeDBusBackend) CloseNotification(id uint32) error {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.closeNotifEr != nil {
		return f.closeNotifEr
	}
	f.closedIDs = append(f.closedIDs, id)
	return nil
}

func (f *fakeDBusBackend) Close() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.closed = true
	return nil
}

func TestDBusNotifierLifecycleAndHints(t *testing.T) {
	backend := &fakeDBusBackend{}
	sigCh := make(chan *dbus.Signal)
	n := newDBusNotifier("", "/usr/share/icons/who-writes.png", nil, backend, sigCh)
	defer func() { _ = n.Close() }()

	// 1. First typing notification: replacesID=0, urgency=1, timeout=30000, not silent.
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

	// 2. Replace with ghost notification: replacesID=1, urgency=2, timeout=0, silent=true.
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

	// 3. Health notification gets a new ID (3), urgency=1, timeout=0.
	err = n.Show(model.Notification{
		Key:   model.HealthKey,
		Kind:  model.KindHealth,
		Title: "Who Writes bağlantısı koptu",
		Body:  "Yeniden bağlanmaya çalışılıyor",
	})
	if err != nil {
		t.Fatalf("Show health: %v", err)
	}

	if len(backend.notifies) != 3 {
		t.Fatalf("len(notifies) = %d, want 3", len(backend.notifies))
	}

	first := backend.notifies[0]
	if first.appName != defaultAppName {
		t.Errorf("appName = %q, want %q", first.appName, defaultAppName)
	}
	if first.replacesID != 0 {
		t.Errorf("first.replacesID = %d, want 0", first.replacesID)
	}
	if first.appIcon != "/usr/share/icons/who-writes.png" {
		t.Errorf("appIcon = %q", first.appIcon)
	}
	if len(first.actions) != 0 {
		t.Errorf("actions = %v, want empty", first.actions)
	}
	if first.expireTimeout != 30000 {
		t.Errorf("first.expireTimeout = %d, want 30000", first.expireTimeout)
	}
	if u, ok := first.hints["urgency"].Value().(byte); !ok || u != 1 {
		t.Errorf("first urgency = %#v, want byte(1)", first.hints["urgency"].Value())
	}
	if de, ok := first.hints["desktop-entry"].Value().(string); !ok || de != "who-writes" {
		t.Errorf("desktop-entry = %#v, want who-writes", first.hints["desktop-entry"].Value())
	}
	if cat, ok := first.hints["category"].Value().(string); !ok || cat != "im.received" {
		t.Errorf("category = %#v, want im.received", first.hints["category"].Value())
	}
	if _, exists := first.hints["suppress-sound"]; exists {
		t.Errorf("suppress-sound should not be set when Silent=false")
	}

	second := backend.notifies[1]
	if second.replacesID != 0 {
		t.Errorf("second.replacesID = %d, want 0 (ghost must pop up fresh)", second.replacesID)
	}
	if len(backend.closedIDs) != 1 || backend.closedIDs[0] != 1 {
		t.Errorf("typing notification not closed before ghost: closedIDs = %v", backend.closedIDs)
	}
	if second.expireTimeout != 0 {
		t.Errorf("second.expireTimeout = %d, want 0", second.expireTimeout)
	}
	if u, ok := second.hints["urgency"].Value().(byte); !ok || u != 2 {
		t.Errorf("second urgency = %#v, want byte(2)", second.hints["urgency"].Value())
	}
	if ss, ok := second.hints["suppress-sound"].Value().(bool); !ok || !ss {
		t.Errorf("suppress-sound = %#v, want true", second.hints["suppress-sound"].Value())
	}

	third := backend.notifies[2]
	if third.replacesID != 0 {
		t.Errorf("third.replacesID = %d, want 0", third.replacesID)
	}
	if third.expireTimeout != 0 {
		t.Errorf("third.expireTimeout = %d, want 0", third.expireTimeout)
	}
	if u, ok := third.hints["urgency"].Value().(byte); !ok || u != 1 {
		t.Errorf("third urgency = %#v, want byte(1)", third.hints["urgency"].Value())
	}

	// 4. NotificationClosed signal clears ID 1 from map synchronously (unbuffered channel barrier).
	sigCh <- &dbus.Signal{Name: dbusClosedSignal, Body: []any{uint32(2), uint32(2)}}
	sigCh <- &dbus.Signal{Name: "ignored.signal"}

	// Dismissing already-closed key must not call CloseNotification.
	if err := n.Dismiss("chat1|sender1"); err != nil {
		t.Fatalf("Dismiss after signal: %v", err)
	}
	if len(backend.closedIDs) != 1 {
		t.Fatalf("closedIDs = %v, want only the pre-ghost close", backend.closedIDs)
	}

	// Showing chat1|sender1 again must use replacesID=0.
	if err := n.Show(model.Notification{Key: "chat1|sender1", Kind: model.KindTyping}); err != nil {
		t.Fatalf("Show after closed signal: %v", err)
	}
	if got := backend.notifies[3].replacesID; got != 0 {
		t.Errorf("replacesID after closed signal = %d, want 0", got)
	}

	// 5. Dismiss health (ID 2) calls CloseNotification(2).
	if err := n.Dismiss(model.HealthKey); err != nil {
		t.Fatalf("Dismiss health: %v", err)
	}
	if len(backend.closedIDs) != 2 || backend.closedIDs[1] != 3 {
		t.Fatalf("closedIDs = %v, want [1 3]", backend.closedIDs)
	}

	// Second Dismiss is a no-op.
	if err := n.Dismiss(model.HealthKey); err != nil {
		t.Fatalf("second Dismiss health: %v", err)
	}
	if len(backend.closedIDs) != 2 {
		t.Fatalf("closedIDs = %v, want [1 3]", backend.closedIDs)
	}

	// 6. Close makes subsequent operations return errClosed, and is idempotent.
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
	if err := n.Close(); err != nil {
		t.Fatalf("second Close: %v", err)
	}
	if !errors.Is(n.Show(model.Notification{Key: "k"}), errClosed) {
		t.Errorf("Show after Close should return errClosed")
	}
	if !errors.Is(n.Dismiss("k"), errClosed) {
		t.Errorf("Dismiss after Close should return errClosed")
	}
}

func TestDBusNotifierErrorsWrapped(t *testing.T) {
	wantErr := errors.New("bus down")
	backend := &fakeDBusBackend{notifyErr: wantErr}
	n := newDBusNotifier("Who Writes", "", nil, backend, nil)
	defer func() { _ = n.Close() }()

	err := n.Show(model.Notification{Key: "k1", Kind: model.KindTyping})
	if !errors.Is(err, wantErr) {
		t.Fatalf("Show err = %v, want wrapped %v", err, wantErr)
	}
	if n.ids.replacesID("k1") != 0 {
		t.Errorf("failed Show should not record an id")
	}

	backend.notifyErr = nil
	if err := n.Show(model.Notification{Key: "k1", Kind: model.KindTyping}); err != nil {
		t.Fatalf("Show: %v", err)
	}
	backend.closeNotifEr = wantErr
	if err := n.Dismiss("k1"); !errors.Is(err, wantErr) {
		t.Fatalf("Dismiss err = %v, want wrapped %v", err, wantErr)
	}
}

func TestDBusNotifierConcurrent(t *testing.T) {
	backend := &fakeDBusBackend{}
	sigCh := make(chan *dbus.Signal, 16)
	n := newDBusNotifier("Who Writes", "", nil, backend, sigCh)

	var wg sync.WaitGroup
	for g := 0; g < 6; g++ {
		wg.Add(1)
		go func(idx int) {
			defer wg.Done()
			key := "chat|sender"
			for i := 0; i < 50; i++ {
				_ = n.Show(model.Notification{Key: key, Kind: model.KindTyping})
				if i%4 == 0 {
					_ = n.Dismiss(key)
				}
				if i%7 == 0 {
					select {
					case sigCh <- &dbus.Signal{Name: dbusClosedSignal, Body: []any{uint32(idx + 1), uint32(1)}}:
					default:
					}
				}
			}
		}(g)
	}
	wg.Wait()
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
}
