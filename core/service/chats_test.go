package service

import (
	"context"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
)

const (
	cAli  = "905321000001@s.whatsapp.net"
	cPush = "905321000003@s.whatsapp.net"
	cBare = "905321000004@s.whatsapp.net"
	cSelf = "905320000000@s.whatsapp.net"
	cGrp  = "120363000001@g.us"
)

func chatsHarness(t *testing.T) *harness {
	t.Helper()
	base := time.Date(2026, 11, 23, 10, 0, 0, 0, time.UTC) // Monday
	h := newHarness(t, base, "linux", func(st *store.Store) {
		ctx := context.Background()
		_ = st.UpsertContacts(ctx, []model.Contact{
			{ID: cAli, Name: "Ali Veli"},
			{ID: cPush, PushName: "Zeki"},
			{ID: cBare},
			{ID: cSelf, Name: "Ben"},
			{ID: "777@lid"},
			{ID: cGrp, Name: "Aile", IsGroup: true, MemberCount: 7},
		})
		add := func(id, chat, sender string, group bool, state string, min int) {
			at := base.Add(time.Duration(min) * time.Minute)
			end := at.Add(2 * time.Second)
			_ = st.UpsertSession(ctx, model.Session{
				ID: id, ChatID: chat, SenderID: sender, IsGroup: group, StartedAt: at, LastSignalAt: end,
				EndedAt: &end, Signals: 2, TypedMs: 2000, State: state,
			})
		}
		add("a1", cAli, cAli, false, model.SessionAbandoned, 1)
		add("a2", cGrp, cAli, true, model.SessionAbandoned, 5)
		add("a3", cGrp, cPush, true, model.SessionSent, 6)
		_, _ = st.SetRule(ctx, model.Rule{ContactID: cAli, Mode: model.ModeLog, VIP: true})
	})
	h.wa.mu.Lock()
	h.wa.status.Me = &model.Me{JID: cSelf, Name: "Ben", Phone: "905320000000"}
	h.wa.mu.Unlock()
	return h
}

func TestChatsListService(t *testing.T) {
	h := chatsHarness(t)
	ctx := context.Background()
	f := false
	tr := true

	tests := []struct {
		name      string
		p         api.ChatsListParams
		wantIDs   []string
		wantTotal int
	}{
		{"default activeOnly true", api.ChatsListParams{Kind: "contact"}, []string{cPush, cAli}, 2},
		{"explicit true", api.ChatsListParams{Kind: "contact", ActiveOnly: &tr}, []string{cPush, cAli}, 2},
		{"activeOnly false: saved + push, no self, no unnamed LID/bare", api.ChatsListParams{Kind: "contact", ActiveOnly: &f}, []string{cPush, cAli}, 2},
		{"query", api.ChatsListParams{Kind: "contact", ActiveOnly: &f, Query: "ali"}, []string{cAli}, 1},
		{"limit/offset", api.ChatsListParams{Kind: "contact", Limit: 1, Offset: 1}, []string{cAli}, 2},
		{"limit above max is clamped", api.ChatsListParams{Kind: "contact", Limit: 9999}, []string{cPush, cAli}, 2},
		{"groups", api.ChatsListParams{Kind: "group"}, []string{cGrp}, 1},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			res, err := h.svc.ChatsList(ctx, tc.p)
			if err != nil {
				t.Fatal(err)
			}
			var ids []string
			for _, c := range res.Items {
				ids = append(ids, c.ID)
			}
			if len(ids) != len(tc.wantIDs) || res.Total != tc.wantTotal {
				t.Fatalf("ids = %v total=%d, want %v total=%d", ids, res.Total, tc.wantIDs, tc.wantTotal)
			}
			for i := range ids {
				if ids[i] != tc.wantIDs[i] {
					t.Fatalf("ids = %v, want %v", ids, tc.wantIDs)
				}
			}
		})
	}

	res, _ := h.svc.ChatsList(ctx, api.ChatsListParams{Kind: "contact", ActiveOnly: &f})
	for _, c := range res.Items {
		if c.ID == cAli && (c.Mode != model.ModeLog || !c.VIP || c.Title != "Ali Veli") {
			t.Fatalf("ali = %+v", c)
		}
		if c.ID == cPush && c.Title != "~ Zeki" {
			t.Fatalf("zeki = %+v", c)
		}
	}
	if _, err := h.svc.ChatsList(ctx, api.ChatsListParams{Kind: "nope"}); err == nil {
		t.Fatal("expected error for invalid kind")
	}
}

func TestGroupsPulseService(t *testing.T) {
	h := chatsHarness(t)
	ctx := context.Background()
	h.wa.mu.Lock()
	h.wa.participants[cGrp] = []model.Contact{
		{ID: cAli, Name: "Ali Veli"},
		{ID: cBare},
		{ID: cSelf, Name: "Ben"},
	}
	h.wa.mu.Unlock()

	p, err := h.svc.GroupsPulse(ctx, cGrp)
	if err != nil {
		t.Fatal(err)
	}
	if p.Group.Title != "Aile" || p.Group.Subtitle != "7 üye" || p.Group.Total != 2 {
		t.Fatalf("group = %+v", p.Group)
	}
	var ids []string
	for _, m := range p.Members {
		ids = append(ids, m.ID)
	}
	if len(ids) != 3 || ids[2] != cBare {
		t.Fatalf("members = %v (self must be hidden, silent participant last)", ids)
	}
	if len(p.Leaders) != 1 || p.Leaders[0].ID != cAli {
		t.Fatalf("leaders = %+v", p.Leaders)
	}
	if p.Busiest == nil || p.Busiest.Day != 0 || p.Busiest.Hour != 10 {
		t.Fatalf("busiest = %+v", p.Busiest)
	}
	if p.Heatmap[0][10] != 2 || len(p.Live) != 0 {
		t.Fatalf("heatmap/live = %d / %d", p.Heatmap[0][10], len(p.Live))
	}

	// Disconnected: only session-derived members, still works.
	h.wa.setStatus(model.ConnDisconnected)
	p, err = h.svc.GroupsPulse(ctx, cGrp)
	if err != nil || len(p.Members) != 2 {
		t.Fatalf("offline pulse members = %d err=%v", len(p.Members), err)
	}
}

func TestSessionsListCarriesTitles(t *testing.T) {
	h := chatsHarness(t)
	res, err := h.svc.SessionsList(context.Background(), api.SessionsListParams{})
	if err != nil {
		t.Fatal(err)
	}
	by := map[string]api.SessionDTO{}
	for _, s := range res.Items {
		by[s.ID] = s
	}
	a1 := by["a1"]
	if a1.SenderTitle != "Ali Veli" || a1.SenderSubtitle != "+90 532 100 00 01" || a1.ChatTitle != "Ali Veli" ||
		a1.SenderName != a1.SenderTitle || a1.ChatName != a1.ChatTitle {
		t.Fatalf("a1 = %+v", a1)
	}
	a3 := by["a3"]
	if a3.SenderTitle != "~ Zeki" || a3.SenderSubtitle != "+90 532 100 00 03 · Rehberde kayıtlı değil" || a3.ChatTitle != "Aile" {
		t.Fatalf("a3 = %+v", a3)
	}
}

func TestPushNameHandlerPersistsAndNotifies(t *testing.T) {
	h := chatsHarness(t)
	ctx := context.Background()

	// A burst of distinct push names must coalesce into one contacts.changed.
	h.wa.handlers.OnPushName(cBare, "Bare")
	h.wa.handlers.OnPushName(cBare, "Bare Kişi")
	h.clk.Advance(pushNameEventDelay)
	deadline := time.After(2 * time.Second)
wait:
	for {
		select {
		case ev := <-h.evCh:
			if ev.Method == api.EventContactsChanged {
				break wait
			}
		case <-deadline:
			t.Fatal("contacts.changed not published after push name")
		}
	}
	c, err := h.st.GetContact(ctx, cBare)
	if err != nil || c.PushName != "Bare Kişi" || c.Name != "" {
		t.Fatalf("contact = %+v err=%v", c, err)
	}
	if got := h.svc.lookupName(ctx, cBare); got != "~ Bare Kişi" {
		t.Fatalf("name cache = %q", got)
	}

	select {
	case ev := <-h.evCh:
		if ev.Method == api.EventContactsChanged {
			t.Fatal("push-name burst was not coalesced into a single event")
		}
	case <-time.After(150 * time.Millisecond):
	}

	// Meaningless or unchanged names write nothing and publish nothing.
	h.wa.handlers.OnPushName(cBare, ".")
	h.wa.handlers.OnPushName(cBare, "Bare Kişi")
	h.clk.Advance(pushNameEventDelay)
	select {
	case ev := <-h.evCh:
		if ev.Method == api.EventContactsChanged {
			t.Fatal("unexpected contacts.changed for no-op push name")
		}
	case <-time.After(150 * time.Millisecond):
	}
	if c, _ := h.st.GetContact(ctx, cBare); c.PushName != "Bare Kişi" {
		t.Fatalf("push name overwritten: %+v", c)
	}
}
