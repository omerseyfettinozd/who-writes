package service

import (
	"context"
	"encoding/json"
	"errors"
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
		// cAli has DM session a1; cPush only typed in group (a3) so excluded from activeOnly contacts.
		{"default activeOnly true", api.ChatsListParams{Kind: "contact"}, []string{cAli}, 1},
		{"explicit true", api.ChatsListParams{Kind: "contact", ActiveOnly: &tr}, []string{cAli}, 1},
		{"activeOnly false: saved + push, no self, no unnamed LID/bare", api.ChatsListParams{Kind: "contact", ActiveOnly: &f}, []string{cAli, cPush}, 2},
		{"query", api.ChatsListParams{Kind: "contact", ActiveOnly: &f, Query: "ali"}, []string{cAli}, 1},
		{"limit/offset", api.ChatsListParams{Kind: "contact", ActiveOnly: &f, Limit: 1, Offset: 1}, []string{cPush}, 2},
		{"limit above max is clamped", api.ChatsListParams{Kind: "contact", Limit: 9999}, []string{cAli}, 1},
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
		if c.ID == cAli && (c.Mode != model.ModeLog || !c.VIP || c.Title != "Ali Veli" || c.Total != 1 || c.Ghost != 1) {
			t.Fatalf("ali = %+v", c)
		}
		if c.ID == cPush && (c.Title != "~ Zeki" || c.Total != 0 || c.LastActivityAt != nil || c.LastState != "") {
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

func TestChatsGetService(t *testing.T) {
	h := chatsHarness(t)
	ctx := context.Background()

	// Saved contact: DM counts only (a1), group session (a2) excluded.
	got, err := h.svc.ChatsGet(ctx, cAli)
	if err != nil {
		t.Fatal(err)
	}
	if got.ID != cAli || got.Title != "Ali Veli" || !got.IsSaved || got.Total != 1 || got.Ghost != 1 || got.Sent != 0 ||
		got.Mode != model.ModeLog || !got.VIP {
		t.Fatalf("saved contact = %+v", got)
	}

	// Unsaved with pushName who only typed in a group: zero DM counts.
	got, err = h.svc.ChatsGet(ctx, cPush)
	if err != nil {
		t.Fatal(err)
	}
	if got.Title != "~ Zeki" || got.Subtitle != "+90 532 100 00 03 · Rehberde kayıtlı değil" ||
		got.IsSaved || got.Total != 0 || got.Sent != 0 || got.Ghost != 0 || got.LastActivityAt != nil || got.LastState != "" {
		t.Fatalf("unsaved+push = %+v", got)
	}

	// Unknown phone number (not in contacts or sessions).
	const unknownPN = "905329998877@s.whatsapp.net"
	got, err = h.svc.ChatsGet(ctx, unknownPN)
	if err != nil {
		t.Fatal(err)
	}
	if got.ID != unknownPN || got.Title != "+90 532 999 88 77" || got.Subtitle != "Rehberde kayıtlı değil" ||
		got.Total != 0 || got.LastActivityAt != nil {
		t.Fatalf("unknown PN = %+v", got)
	}

	// Group.
	got, err = h.svc.ChatsGet(ctx, cGrp)
	if err != nil {
		t.Fatal(err)
	}
	if !got.IsGroup || got.Title != "Aile" || got.Subtitle != "7 üye" || got.Total != 2 || got.LastSenderTitle != "~ Zeki" {
		t.Fatalf("group = %+v", got)
	}

	// Own account ID is returned (unlike ChatsList which hides self).
	got, err = h.svc.ChatsGet(ctx, cSelf)
	if err != nil {
		t.Fatal(err)
	}
	if got.ID != cSelf || got.Title != "Ben" {
		t.Fatalf("self = %+v", got)
	}

	// Invalid ID surfaces ErrInvalidInput and maps to -32602 through Router.
	if _, err := h.svc.ChatsGet(ctx, "invalid"); !errors.Is(err, store.ErrInvalidInput) {
		t.Fatalf("expected ErrInvalidInput, got %v", err)
	}
	router := api.NewRouter(h.svc, nil)
	rawResp := router.Handle(ctx, []byte(`{"jsonrpc":"2.0","id":1,"method":"chats.get","params":{"id":"invalid"}}`))
	var resp struct {
		Error *api.RPCError `json:"error"`
	}
	if err := json.Unmarshal(rawResp, &resp); err != nil || resp.Error == nil || resp.Error.Code != api.CodeInvalidParams {
		t.Fatalf("invalid id rpc resp = %s (err=%v)", rawResp, err)
	}
}

func TestDMOnlyRuleAcrossServiceEndpoints(t *testing.T) {
	h := chatsHarness(t)
	ctx := context.Background()

	// cPush only typed in group cGrp (a3), cAli typed in DM (a1, m+1) and group (a2, m+5).
	active, err := h.svc.ChatsList(ctx, api.ChatsListParams{Kind: "contact"})
	if err != nil {
		t.Fatal(err)
	}
	if active.Total != 1 || len(active.Items) != 1 || active.Items[0].ID != cAli {
		t.Fatalf("active contacts = %+v", active)
	}
	if active.Items[0].Total != 1 || active.Items[0].Ghost != 1 {
		t.Fatalf("cAli DM counts = %+v", active.Items[0])
	}

	// StatsContact only counts DM sessions.
	pushStats, err := h.svc.StatsContact(ctx, cPush)
	if err != nil {
		t.Fatal(err)
	}
	if pushStats.Total != 0 || pushStats.Sent != 0 || pushStats.LastSeenTypingAt != nil {
		t.Fatalf("StatsContact(group-only) = %+v", pushStats)
	}
	aliStats, err := h.svc.StatsContact(ctx, cAli)
	if err != nil {
		t.Fatal(err)
	}
	if aliStats.Total != 1 || aliStats.Ghost != 1 || aliStats.Sent != 0 {
		t.Fatalf("StatsContact(cAli) = %+v", aliStats)
	}

	// GroupsPulse continues to include group sessions for both cAli and cPush.
	pulse, err := h.svc.GroupsPulse(ctx, cGrp)
	if err != nil {
		t.Fatal(err)
	}
	if pulse.Group.Total != 2 || len(pulse.Members) != 2 {
		t.Fatalf("pulse = %+v", pulse)
	}
	mem := map[string]model.MemberStat{}
	for _, m := range pulse.Members {
		mem[m.ID] = m
	}
	if mem[cPush].Total != 1 || mem[cPush].Sent != 1 || mem[cAli].Total != 1 || mem[cAli].Ghost != 1 {
		t.Fatalf("pulse members = %+v", mem)
	}
}
