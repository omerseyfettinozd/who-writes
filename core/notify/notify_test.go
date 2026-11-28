package notify

import (
	"encoding/json"
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func TestFormat(t *testing.T) {
	loc := time.FixedZone("TRT", 3*60*60)
	ended := time.Date(2026, 11, 28, 21, 42, 10, 0, loc)
	lastSig := time.Date(2026, 11, 28, 20, 15, 0, 0, loc)
	wantEndedClock := ended.Local().Format("15:04")
	wantLastClock := lastSig.Local().Format("15:04")

	dmSession := func(media string, typedMs int64, withEnded bool) model.Session {
		s := model.Session{
			ID:           "01TESTDM",
			ChatID:       "905551112233@s.whatsapp.net",
			SenderID:     "905551112233@s.whatsapp.net",
			IsGroup:      false,
			Media:        media,
			LastSignalAt: lastSig,
			TypedMs:      typedMs,
		}
		if withEnded {
			e := ended
			s.EndedAt = &e
		}
		return s
	}

	groupSession := func(media string, typedMs int64, withEnded bool) model.Session {
		s := model.Session{
			ID:           "01TESTGRP",
			ChatID:       "120363000000@g.us",
			SenderID:     "905559998877@s.whatsapp.net",
			IsGroup:      true,
			Media:        media,
			LastSignalAt: lastSig,
			TypedMs:      typedMs,
		}
		if withEnded {
			e := ended
			s.EndedAt = &e
		}
		return s
	}

	tests := []struct {
		name      string
		kind      string
		session   model.Session
		names     Names
		lang      string
		wantTitle string
		wantBody  string
	}{
		// --- typing × tr ---
		{
			name:      "typing dm text tr",
			kind:      model.KindTyping,
			session:   dmSession(model.MediaText, 0, false),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "✍️ Mehmet yazıyor…",
			wantBody:  "Şu an sana yazıyor",
		},
		{
			name:      "typing group text tr",
			kind:      model.KindTyping,
			session:   groupSession(model.MediaText, 0, false),
			names:     Names{Sender: "Ahmet", Chat: "Aile Grubu"},
			lang:      "tr",
			wantTitle: "✍️ Ahmet · Aile Grubu",
			wantBody:  "Grupta yazıyor",
		},
		{
			name:      "typing dm audio tr",
			kind:      model.KindTyping,
			session:   dmSession(model.MediaAudio, 0, false),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "🎙️ Mehmet ses kaydediyor…",
			wantBody:  "",
		},
		{
			name:      "typing group audio tr",
			kind:      model.KindTyping,
			session:   groupSession(model.MediaAudio, 0, false),
			names:     Names{Sender: "Ahmet", Chat: "Aile Grubu"},
			lang:      "tr",
			wantTitle: "🎙️ Ahmet · Aile Grubu",
			wantBody:  "Grupta ses kaydediyor",
		},

		// --- typing × en ---
		{
			name:      "typing dm text en",
			kind:      model.KindTyping,
			session:   dmSession(model.MediaText, 0, false),
			names:     Names{Sender: "Mehmet"},
			lang:      "en",
			wantTitle: "✍️ Mehmet is typing…",
			wantBody:  "Typing to you now",
		},
		{
			name:      "typing group text en",
			kind:      model.KindTyping,
			session:   groupSession(model.MediaText, 0, false),
			names:     Names{Sender: "Ahmet", Chat: "Family Group"},
			lang:      "en",
			wantTitle: "✍️ Ahmet · Family Group",
			wantBody:  "Typing in group",
		},
		{
			name:      "typing dm audio en",
			kind:      model.KindTyping,
			session:   dmSession(model.MediaAudio, 0, false),
			names:     Names{Sender: "Mehmet"},
			lang:      "en",
			wantTitle: "🎙️ Mehmet is recording audio…",
			wantBody:  "",
		},
		{
			name:      "typing group audio en",
			kind:      model.KindTyping,
			session:   groupSession(model.MediaAudio, 0, false),
			names:     Names{Sender: "Ahmet", Chat: "Family Group"},
			lang:      "en",
			wantTitle: "🎙️ Ahmet · Family Group",
			wantBody:  "Recording audio in group",
		},

		// --- ghost × tr ---
		{
			name:      "ghost dm text tr",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaText, 14000, true),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "👀 Mehmet yazdı ama göndermedi",
			wantBody:  "14 sn yazdı · " + wantEndedClock,
		},
		{
			name:      "ghost group text tr",
			kind:      model.KindGhost,
			session:   groupSession(model.MediaText, 125000, true),
			names:     Names{Sender: "Ahmet", Chat: "Aile Grubu"},
			lang:      "tr",
			wantTitle: "👀 Ahmet yazdı ama göndermedi",
			wantBody:  "Aile Grubu · 2 dk 5 sn yazdı · " + wantEndedClock,
		},
		{
			name:      "ghost dm audio tr",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaAudio, 8000, true),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "🎙️ Mehmet ses kaydetti ama göndermedi",
			wantBody:  "8 sn kayıt · " + wantEndedClock,
		},
		{
			name:      "ghost group audio tr",
			kind:      model.KindGhost,
			session:   groupSession(model.MediaAudio, 65000, true),
			names:     Names{Sender: "Ahmet", Chat: "Aile Grubu"},
			lang:      "tr",
			wantTitle: "🎙️ Ahmet ses kaydetti ama göndermedi",
			wantBody:  "Aile Grubu · 1 dk 5 sn kayıt · " + wantEndedClock,
		},

		// --- ghost × en ---
		{
			name:      "ghost dm text en",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaText, 14000, true),
			names:     Names{Sender: "Mehmet"},
			lang:      "en",
			wantTitle: "👀 Mehmet typed but didn't send",
			wantBody:  "14s typed · " + wantEndedClock,
		},
		{
			name:      "ghost group text en",
			kind:      model.KindGhost,
			session:   groupSession(model.MediaText, 125000, true),
			names:     Names{Sender: "Ahmet", Chat: "Family Group"},
			lang:      "en",
			wantTitle: "👀 Ahmet typed but didn't send",
			wantBody:  "Family Group · 2m 5s typed · " + wantEndedClock,
		},
		{
			name:      "ghost dm audio en",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaAudio, 8000, true),
			names:     Names{Sender: "Mehmet"},
			lang:      "en",
			wantTitle: "🎙️ Mehmet recorded audio but didn't send",
			wantBody:  "8s recorded · " + wantEndedClock,
		},
		{
			name:      "ghost group audio en",
			kind:      model.KindGhost,
			session:   groupSession(model.MediaAudio, 65000, true),
			names:     Names{Sender: "Ahmet", Chat: "Family Group"},
			lang:      "en",
			wantTitle: "🎙️ Ahmet recorded audio but didn't send",
			wantBody:  "Family Group · 1m 5s recorded · " + wantEndedClock,
		},

		// --- edge cases ---
		{
			name:      "ghost falls back to LastSignalAt when EndedAt is nil",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaText, 5000, false),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "👀 Mehmet yazdı ama göndermedi",
			wantBody:  "5 sn yazdı · " + wantLastClock,
		},
		{
			name:      "fallback to JIDs when names empty",
			kind:      model.KindTyping,
			session:   groupSession(model.MediaText, 0, false),
			names:     Names{},
			lang:      "tr",
			wantTitle: "✍️ 905559998877@s.whatsapp.net · 120363000000@g.us",
			wantBody:  "Grupta yazıyor",
		},
		{
			name:      "mixed media treated as text",
			kind:      model.KindGhost,
			session:   dmSession(model.MediaMixed, 10000, true),
			names:     Names{Sender: "Mehmet"},
			lang:      "tr",
			wantTitle: "👀 Mehmet yazdı ama göndermedi",
			wantBody:  "10 sn yazdı · " + wantEndedClock,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			got := Format(tc.kind, tc.session, tc.names, tc.lang)
			if got.Key != tc.session.Identity().Key() {
				t.Errorf("Key = %q, want %q", got.Key, tc.session.Identity().Key())
			}
			if got.Kind != tc.kind {
				t.Errorf("Kind = %q, want %q", got.Kind, tc.kind)
			}
			if got.Title != tc.wantTitle {
				t.Errorf("Title = %q, want %q", got.Title, tc.wantTitle)
			}
			if got.Body != tc.wantBody {
				t.Errorf("Body = %q, want %q", got.Body, tc.wantBody)
			}
			if got.ChatID != tc.session.ChatID {
				t.Errorf("ChatID = %q, want %q", got.ChatID, tc.session.ChatID)
			}
			if got.SenderID != tc.session.SenderID {
				t.Errorf("SenderID = %q, want %q", got.SenderID, tc.session.SenderID)
			}
			if got.Media != tc.session.Media {
				t.Errorf("Media = %q, want %q", got.Media, tc.session.Media)
			}
		})
	}
}

func TestFormatDuration(t *testing.T) {
	tests := []struct {
		ms   int64
		en   bool
		want string
	}{
		{-1000, false, "0 sn"},
		{0, false, "0 sn"},
		{999, false, "0 sn"},
		{1500, false, "1 sn"},
		{14000, false, "14 sn"},
		{59999, false, "59 sn"},
		{60000, false, "1 dk"},
		{120000, false, "2 dk"},
		{125000, false, "2 dk 5 sn"},
		{0, true, "0s"},
		{14000, true, "14s"},
		{59000, true, "59s"},
		{60000, true, "1m"},
		{125000, true, "2m 5s"},
	}
	for _, tc := range tests {
		if got := formatDuration(tc.ms, tc.en); got != tc.want {
			t.Errorf("formatDuration(%d, %v) = %q, want %q", tc.ms, tc.en, got, tc.want)
		}
	}
}

func TestFormatHealth(t *testing.T) {
	tests := []struct {
		conn      string
		lang      string
		wantTitle string
		wantBody  string
		reason    string
	}{
		{
			conn:      model.ConnDisconnected,
			lang:      "tr",
			reason:    "oturum başka yerde açıldı.",
			wantTitle: "Who Writes bağlantısı koptu",
			wantBody:  "Bağlantı kesildi: oturum başka yerde açıldı. Uygulamadan yeniden bağlan.",
		},
		{
			conn:      model.ConnDisconnected,
			lang:      "en",
			reason:    "stream replaced",
			wantTitle: "Who Writes disconnected",
			wantBody:  "Disconnected: stream replaced. Reconnect from the app.",
		},
		{
			conn:      model.ConnDisconnected,
			lang:      "tr",
			wantTitle: "Who Writes bağlantısı koptu",
			wantBody:  "Yeniden bağlanmaya çalışılıyor",
		},
		{
			conn:      model.ConnLoggedOut,
			lang:      "tr",
			wantTitle: "Who Writes bağlantısı koptu",
			wantBody:  "Yeniden eşleştirmen gerekiyor",
		},
		{
			conn:      model.ConnDisconnected,
			lang:      "en",
			wantTitle: "Who Writes disconnected",
			wantBody:  "Trying to reconnect",
		},
		{
			conn:      model.ConnLoggedOut,
			lang:      "en",
			wantTitle: "Who Writes disconnected",
			wantBody:  "You need to pair again",
		},
	}

	for _, tc := range tests {
		got := FormatHealth(tc.conn, tc.lang, tc.reason)
		if got.Key != model.HealthKey {
			t.Errorf("Key = %q, want %q", got.Key, model.HealthKey)
		}
		if got.Kind != model.KindHealth {
			t.Errorf("Kind = %q, want %q", got.Kind, model.KindHealth)
		}
		if got.Title != tc.wantTitle {
			t.Errorf("Title = %q, want %q", got.Title, tc.wantTitle)
		}
		if got.Body != tc.wantBody {
			t.Errorf("Body = %q, want %q", got.Body, tc.wantBody)
		}
	}
}

func TestNoopNotifier(t *testing.T) {
	n := NewNoop()
	if err := n.Show(model.Notification{Key: "k", Kind: model.KindTyping}); err != nil {
		t.Fatalf("Show: %v", err)
	}
	if err := n.Dismiss("k"); err != nil {
		t.Fatalf("Dismiss: %v", err)
	}
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
}

func TestCallbackNotifier(t *testing.T) {
	type call struct {
		method  string
		payload []byte
	}
	var calls []call
	n := NewCallback(func(method string, payload []byte) {
		cp := append([]byte(nil), payload...)
		calls = append(calls, call{method: method, payload: cp})
	})

	want := model.Notification{
		Key:      "chat|sender",
		Kind:     model.KindGhost,
		Title:    "👀 Mehmet yazdı ama göndermedi",
		Body:     "14 sn yazdı · 21:42",
		ChatID:   "chat",
		SenderID: "sender",
		Media:    model.MediaText,
		Silent:   true,
	}
	if err := n.Show(want); err != nil {
		t.Fatalf("Show: %v", err)
	}
	if err := n.Dismiss("chat|sender"); err != nil {
		t.Fatalf("Dismiss: %v", err)
	}
	if err := n.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}

	if len(calls) != 2 {
		t.Fatalf("len(calls) = %d, want 2", len(calls))
	}

	if calls[0].method != MethodShow {
		t.Errorf("call[0].method = %q, want %q", calls[0].method, MethodShow)
	}
	var gotNotif model.Notification
	if err := json.Unmarshal(calls[0].payload, &gotNotif); err != nil {
		t.Fatalf("unmarshal show payload: %v", err)
	}
	if gotNotif != want {
		t.Errorf("show payload = %+v, want %+v", gotNotif, want)
	}

	if calls[1].method != MethodDismiss {
		t.Errorf("call[1].method = %q, want %q", calls[1].method, MethodDismiss)
	}
	var gotDismiss map[string]string
	if err := json.Unmarshal(calls[1].payload, &gotDismiss); err != nil {
		t.Fatalf("unmarshal dismiss payload: %v", err)
	}
	if len(gotDismiss) != 1 || gotDismiss["key"] != "chat|sender" {
		t.Errorf("dismiss payload = %v, want {key:chat|sender}", gotDismiss)
	}

	// Nil callback must not panic.
	nilCB := NewCallback(nil)
	if err := nilCB.Show(want); err != nil {
		t.Errorf("nil callback Show: %v", err)
	}
	if err := nilCB.Dismiss("k"); err != nil {
		t.Errorf("nil callback Dismiss: %v", err)
	}
}

func TestIDMap(t *testing.T) {
	m := newIDMap()

	if got := m.replacesID("k1"); got != 0 {
		t.Fatalf("initial replacesID = %d, want 0", got)
	}

	// Zero id or empty key ignored.
	m.record("k1", 0)
	m.record("", 10)
	if m.len() != 0 {
		t.Fatalf("len after invalid records = %d, want 0", m.len())
	}

	// Record and query.
	m.record("k1", 42)
	if got := m.replacesID("k1"); got != 42 {
		t.Fatalf("replacesID(k1) = %d, want 42", got)
	}

	// Updating same key with new ID removes stale reverse link.
	m.record("k1", 43)
	if got := m.replacesID("k1"); got != 43 {
		t.Fatalf("replacesID(k1) after update = %d, want 43", got)
	}
	if _, ok := m.closed(42); ok {
		t.Fatalf("stale id 42 should not remain mapped")
	}

	// Daemon reusing ID for another key cleans old key.
	m.record("k2", 43)
	if got := m.replacesID("k1"); got != 0 {
		t.Fatalf("replacesID(k1) after id reuse = %d, want 0", got)
	}
	if got := m.replacesID("k2"); got != 43 {
		t.Fatalf("replacesID(k2) = %d, want 43", got)
	}

	// NotificationClosed removes both sides.
	if key, ok := m.closed(43); !ok || key != "k2" {
		t.Fatalf("closed(43) = (%q, %v), want (k2, true)", key, ok)
	}
	if got := m.replacesID("k2"); got != 0 {
		t.Fatalf("replacesID(k2) after closed = %d, want 0", got)
	}
	if _, ok := m.closed(43); ok {
		t.Fatalf("second closed(43) should return false")
	}

	// Take (Dismiss) removes both sides.
	m.record("k3", 99)
	if id, ok := m.take("k3"); !ok || id != 99 {
		t.Fatalf("take(k3) = (%d, %v), want (99, true)", id, ok)
	}
	if _, ok := m.take("k3"); ok {
		t.Fatalf("second take(k3) should return false")
	}
	if _, ok := m.closed(99); ok {
		t.Fatalf("closed(99) after take should return false")
	}
}

func TestIDMapConcurrent(t *testing.T) {
	m := newIDMap()
	var wg sync.WaitGroup
	for g := 0; g < 8; g++ {
		wg.Add(1)
		go func(worker int) {
			defer wg.Done()
			key := "chat|sender"
			for i := 1; i <= 200; i++ {
				id := uint32(worker*1000 + i)
				_ = m.replacesID(key)
				m.record(key, id)
				if i%3 == 0 {
					m.closed(id)
				}
				if i%5 == 0 {
					m.take(key)
				}
			}
		}(g)
	}
	wg.Wait()
}

func TestDBusPolicy(t *testing.T) {
	if got := dbusUrgency(model.KindTyping); got != 1 {
		t.Errorf("urgency(typing) = %d, want 1", got)
	}
	if got := dbusUrgency(model.KindGhost); got != 2 {
		t.Errorf("urgency(ghost) = %d, want 2", got)
	}
	if got := dbusUrgency(model.KindHealth); got != 1 {
		t.Errorf("urgency(health) = %d, want 1", got)
	}

	if got := dbusExpireTimeout(model.KindTyping); got != 30000 {
		t.Errorf("expire(typing) = %d, want 30000", got)
	}
	if got := dbusExpireTimeout(model.KindGhost); got != 0 {
		t.Errorf("expire(ghost) = %d, want 0", got)
	}
	if got := dbusExpireTimeout(model.KindHealth); got != 0 {
		t.Errorf("expire(health) = %d, want 0", got)
	}
}

func TestFormatUsesLocation(t *testing.T) {
	loc := time.FixedZone("X", 5*60*60)
	ts := time.Date(2026, 11, 28, 10, 30, 0, 0, time.UTC) // 15:30 in loc
	sess := model.Session{
		ID: "g", ChatID: "a@s.whatsapp.net", SenderID: "a@s.whatsapp.net",
		Media: model.MediaText, LastSignalAt: ts, TypedMs: 5000,
	}
	got := Format(model.KindGhost, sess, Names{Sender: "A", Loc: loc}, "en")
	if got.Body != "5s typed · 15:30" {
		t.Errorf("Body = %q", got.Body)
	}
}
