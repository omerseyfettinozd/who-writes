package store

import (
	"context"
	"errors"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	pnAli   = "905321000001@s.whatsapp.net" // saved "Ali Veli"
	pnCivi  = "905321000002@s.whatsapp.net" // saved "Çiğdem"
	pnPush  = "905321000003@s.whatsapp.net" // unsaved, push "Zeki"
	pnBare  = "905321000004@s.whatsapp.net" // unsaved, no push, no sessions
	pnDot   = "905321000005@s.whatsapp.net" // unsaved, meaningless push "." (has sessions)
	pnSelf  = "905320000000@s.whatsapp.net"
	lidSelf = "999000@lid"
	lidNone = "555000@lid" // unnamed LID, no sessions
	lidSess = "555001@lid" // unnamed LID with sessions
	grpA    = "120363000001@g.us"
	grpB    = "120363000002@g.us"
	grpC    = "120363000003@g.us" // never active
)

var chatBase = time.Date(2026, time.November, 23, 10, 0, 0, 0, time.UTC) // Monday

func seedSession(t *testing.T, s *Store, id, chat, sender string, group bool, state, media string, at time.Time, typedMs int64) {
	t.Helper()
	end := at.Add(time.Duration(typedMs) * time.Millisecond)
	if err := s.UpsertSession(context.Background(), model.Session{
		ID: id, ChatID: chat, SenderID: sender, IsGroup: group, Media: media,
		StartedAt: at, LastSignalAt: end, EndedAt: &end, Signals: 2, TypedMs: typedMs, State: state,
	}); err != nil {
		t.Fatalf("seed session %s: %v", id, err)
	}
}

func seedChats(t *testing.T) *Store {
	t.Helper()
	ctx := context.Background()
	s, _ := openTestStore(t)
	if err := s.UpsertContacts(ctx, []model.Contact{
		{ID: pnAli, Name: "Ali Veli"},
		{ID: pnCivi, Name: "Çiğdem", PushName: "cigdem"},
		{ID: pnPush, PushName: "Zeki"},
		{ID: pnBare},
		{ID: pnDot, PushName: "."},
		{ID: pnSelf, Name: "Ben", LID: lidSelf},
		{ID: lidNone},
		{ID: lidSess},
		{ID: grpA, Name: "Aile", IsGroup: true, MemberCount: 12},
		{ID: grpB, Name: "İş Ekibi", IsGroup: true, MemberCount: 4},
		{ID: grpC, Name: "Sessiz Grup", IsGroup: true, MemberCount: 2},
	}); err != nil {
		t.Fatalf("UpsertContacts: %v", err)
	}
	m := func(n int) time.Time { return chatBase.Add(time.Duration(n) * time.Minute) }
	// DMs
	seedSession(t, s, "d1", pnAli, pnAli, false, model.SessionAbandoned, "", m(1), 4000)
	seedSession(t, s, "d2", pnAli, pnAli, false, model.SessionSent, model.MediaAudio, m(5), 3000)
	seedSession(t, s, "d3", pnCivi, pnCivi, false, model.SessionAbandoned, "", m(9), 2000)
	seedSession(t, s, "d4", pnPush, pnPush, false, model.SessionSent, "", m(2), 1000)
	seedSession(t, s, "d5", pnDot, pnDot, false, model.SessionAbandoned, "", m(3), 1000)
	seedSession(t, s, "d6", lidSess, lidSess, false, model.SessionAbandoned, "", m(4), 1000)
	// Groups: Aile (Ali x2 incl. one live, Zeki x1), İş Ekibi (Çiğdem x1)
	seedSession(t, s, "g1", grpA, pnAli, true, model.SessionAbandoned, "", m(10), 2500)
	seedSession(t, s, "g2", grpA, pnPush, true, model.SessionAbandoned, model.MediaAudio, m(12), 2500)
	seedSession(t, s, "g3", grpB, pnCivi, true, model.SessionSent, "", m(7), 2500)
	if err := s.UpsertSession(ctx, model.Session{
		ID: "g4", ChatID: grpA, SenderID: pnAli, IsGroup: true, StartedAt: m(20), LastSignalAt: m(20),
		Signals: 1, State: model.SessionComposing,
	}); err != nil {
		t.Fatal(err)
	}
	for _, r := range []model.Rule{
		{ContactID: pnAli, Mode: model.ModeLog, VIP: true},
		{GroupID: grpA, Mode: model.ModeAll},
		{GroupID: grpA, ContactID: pnPush, Mode: model.ModeOff},
	} {
		if _, err := s.SetRule(ctx, r); err != nil {
			t.Fatalf("SetRule: %v", err)
		}
	}
	return s
}

func chatIDs(items []model.ChatSummary) []string {
	out := make([]string, len(items))
	for i, c := range items {
		out[i] = c.ID
	}
	return out
}

func equalStrings(a, b []string) bool {
	if len(a) != len(b) {
		return false
	}
	for i := range a {
		if a[i] != b[i] {
			return false
		}
	}
	return true
}

func TestListChatsContactsActiveAndAll(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()
	self := []string{pnSelf}

	tests := []struct {
		name       string
		q          ChatsQuery
		wantIDs    []string
		wantTotal  int
		wantAbsent []string
	}{
		{
			name: "activeOnly sorted by last activity desc",
			q:    ChatsQuery{Kind: "contact", ActiveOnly: true, ExcludeIDs: self},
			// DM sessions only: Çiğdem m9 (d3), Ali m5 (d2), LID m4 (d6), dot m3 (d5), Zeki m2 (d4)
			wantIDs:    []string{pnCivi, pnAli, lidSess, pnDot, pnPush},
			wantTotal:  5,
			wantAbsent: []string{pnBare, lidNone, pnSelf},
		},
		{
			name: "all: saved + meaningful push + active; no unnamed LID without sessions, no self",
			q:    ChatsQuery{Kind: "contact", ActiveOnly: false, ExcludeIDs: self},
			// active ones first, never active none left (Bare has neither name nor push)
			wantIDs:    []string{pnCivi, pnAli, lidSess, pnDot, pnPush},
			wantTotal:  5,
			wantAbsent: []string{pnBare, lidNone, pnSelf},
		},
		{
			name:      "paging keeps total",
			q:         ChatsQuery{Kind: "contact", ActiveOnly: true, ExcludeIDs: self, Limit: 2, Offset: 1},
			wantIDs:   []string{pnAli, lidSess},
			wantTotal: 5,
		},
		{
			name:      "offset beyond total",
			q:         ChatsQuery{Kind: "contact", ActiveOnly: true, ExcludeIDs: self, Limit: 2, Offset: 99},
			wantIDs:   []string{},
			wantTotal: 5,
		},
		{
			name:      "self excluded through LID alias",
			q:         ChatsQuery{Kind: "contact", ActiveOnly: false, ExcludeIDs: []string{lidSelf}},
			wantIDs:   []string{pnCivi, pnAli, lidSess, pnDot, pnPush},
			wantTotal: 5,
		},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			items, total, err := s.ListChats(ctx, tc.q)
			if err != nil {
				t.Fatalf("ListChats: %v", err)
			}
			if !equalStrings(chatIDs(items), tc.wantIDs) || total != tc.wantTotal {
				t.Fatalf("ids = %v total=%d, want %v total=%d", chatIDs(items), total, tc.wantIDs, tc.wantTotal)
			}
			got := map[string]bool{}
			for _, c := range items {
				got[c.ID] = true
			}
			for _, id := range tc.wantAbsent {
				if got[id] {
					t.Fatalf("%s must not be listed", id)
				}
			}
		})
	}

	// Without excluding self, the saved self row shows up (proves the filter works).
	items, _, err := s.ListChats(ctx, ChatsQuery{Kind: "contact"})
	if err != nil {
		t.Fatal(err)
	}
	foundSelf := false
	for _, c := range items {
		foundSelf = foundSelf || c.ID == pnSelf
	}
	if !foundSelf {
		t.Fatalf("expected self row without exclusion: %v", chatIDs(items))
	}
}

func TestListChatsFieldsAndTitles(t *testing.T) {
	s := seedChats(t)
	items, _, err := s.ListChats(context.Background(), ChatsQuery{Kind: "contact", ActiveOnly: true, ExcludeIDs: []string{pnSelf}})
	if err != nil {
		t.Fatal(err)
	}
	by := map[string]model.ChatSummary{}
	for _, c := range items {
		by[c.ID] = c
	}

	ali := by[pnAli]
	if ali.Title != "Ali Veli" || ali.Subtitle != "+90 532 100 00 01" || !ali.IsSaved || ali.SavedName != "Ali Veli" || ali.Phone != "905321000001" {
		t.Fatalf("ali identity = %+v", ali)
	}
	// DM sessions only: d1 ghost (m1), d2 sent+audio (m5). Group sessions g1/g4 excluded.
	if ali.Total != 2 || ali.Ghost != 1 || ali.Sent != 1 || ali.Audio != 1 {
		t.Fatalf("ali counts = %+v", ali)
	}
	if ali.LastState != model.SessionSent || ali.LastActivityAt == nil || *ali.LastActivityAt != chatBase.Add(5*time.Minute).UnixMilli() ||
		ali.LastTypedMs == nil || *ali.LastTypedMs != 3000 {
		t.Fatalf("ali last = state %q at %v typed=%v", ali.LastState, ali.LastActivityAt, ali.LastTypedMs)
	}
	if ali.Mode != model.ModeLog || !ali.VIP {
		t.Fatalf("ali rule mode=%q vip=%v", ali.Mode, ali.VIP)
	}

	civi := by[pnCivi]
	if civi.PushName != "cigdem" || civi.Title != "Çiğdem" || civi.LastTypedMs == nil || *civi.LastTypedMs != 2000 || civi.LastState != model.SessionAbandoned {
		t.Fatalf("civi = %+v", civi)
	}
	if civi.Mode != "" || civi.VIP {
		t.Fatalf("civi must have no rule: %+v", civi)
	}

	zeki := by[pnPush]
	if zeki.Title != "~ Zeki" || zeki.Subtitle != "+90 532 100 00 03 · Rehberde kayıtlı değil" || zeki.IsSaved || zeki.SavedName != "" || zeki.PushName != "Zeki" {
		t.Fatalf("zeki = %+v", zeki)
	}
	dot := by[pnDot]
	if dot.Title != "+90 532 100 00 05" || dot.Subtitle != "Rehberde kayıtlı değil" || dot.PushName != "" {
		t.Fatalf("dot (meaningless push) = %+v", dot)
	}
	lid := by[lidSess]
	if lid.Title != "Gizli numara" || lid.Subtitle != "Numara gizli" || lid.Phone != "" {
		t.Fatalf("lid = %+v", lid)
	}
}

func TestListChatsGroups(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()

	items, total, err := s.ListChats(ctx, ChatsQuery{Kind: "group", ActiveOnly: true})
	if err != nil {
		t.Fatal(err)
	}
	// Aile (live m20 / g2 m12) before İş Ekibi (m7).
	if !equalStrings(chatIDs(items), []string{grpA, grpB}) || total != 2 {
		t.Fatalf("active groups = %v total=%d", chatIDs(items), total)
	}
	a := items[0]
	if a.Title != "Aile" || a.Subtitle != "12 üye" || a.MemberCount != 12 || !a.IsGroup {
		t.Fatalf("group identity = %+v", a)
	}
	if a.Total != 3 || a.Ghost != 2 || a.Sent != 0 || a.Audio != 1 || a.Mode != model.ModeAll {
		t.Fatalf("group counts = %+v", a)
	}
	if a.LastSenderTitle != "Ali Veli" || a.LastState != model.SessionComposing {
		t.Fatalf("group last = sender %q state %q", a.LastSenderTitle, a.LastState)
	}

	// activeOnly=false adds the silent group, sorted last (no activity).
	items, total, err = s.ListChats(ctx, ChatsQuery{Kind: "group"})
	if err != nil {
		t.Fatal(err)
	}
	if !equalStrings(chatIDs(items), []string{grpA, grpB, grpC}) || total != 3 {
		t.Fatalf("all groups = %v", chatIDs(items))
	}
	if items[2].LastActivityAt != nil || items[2].Subtitle != "2 üye" {
		t.Fatalf("silent group = %+v", items[2])
	}

	if _, _, err := s.ListChats(ctx, ChatsQuery{Kind: "bogus"}); err == nil {
		t.Fatal("expected invalid kind error")
	}
}

func TestListChatsOrderingTieBreakByFoldedTitle(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	if err := s.UpsertContacts(ctx, []model.Contact{
		{ID: "905320000011@s.whatsapp.net", Name: "Zeynep"},
		{ID: "905320000012@s.whatsapp.net", Name: "Şule"},
		{ID: "905320000013@s.whatsapp.net", Name: "Ahmet"},
		{ID: "905320000014@s.whatsapp.net", Name: "Çağla"},
		{ID: "905320000015@s.whatsapp.net", Name: "Işık"},
	}); err != nil {
		t.Fatal(err)
	}
	// All inactive: ordering by folded title (Ç->c, Ş->s, I/Ş fold to i/s).
	items, _, err := s.ListChats(ctx, ChatsQuery{Kind: "contact"})
	if err != nil {
		t.Fatal(err)
	}
	var titles []string
	for _, c := range items {
		titles = append(titles, c.Title)
	}
	want := []string{"Ahmet", "Çağla", "Işık", "Şule", "Zeynep"}
	if !equalStrings(titles, want) {
		t.Fatalf("titles = %v, want %v", titles, want)
	}

	// Same last activity -> title tie-break.
	at := chatBase
	seedSession(t, s, "t1", "905320000011@s.whatsapp.net", "905320000011@s.whatsapp.net", false, model.SessionSent, "", at, 1000)
	seedSession(t, s, "t2", "905320000012@s.whatsapp.net", "905320000012@s.whatsapp.net", false, model.SessionSent, "", at, 1000)
	items, _, err = s.ListChats(ctx, ChatsQuery{Kind: "contact", ActiveOnly: true})
	if err != nil {
		t.Fatal(err)
	}
	if items[0].Title != "Şule" || items[1].Title != "Zeynep" {
		t.Fatalf("tie break = %q, %q", items[0].Title, items[1].Title)
	}
}

func TestListChatsQuery(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()
	tests := []struct {
		name  string
		kind  string
		query string
		want  []string
	}{
		{"saved name turkish fold", "contact", "cigdem", []string{pnCivi}},
		{"saved name upper dotted", "contact", "ÇİĞDEM", []string{pnCivi}},
		{"push name of saved contact", "contact", "CIGD", []string{pnCivi}},
		{"push name unsaved", "contact", "zeki", []string{pnPush}},
		{"phone digits", "contact", "905321000001", []string{pnAli}},
		{"phone with spaces", "contact", "+90 532 100 00 03", []string{pnPush}},
		{"national format digits", "contact", "532 100 00 01", []string{pnAli}},
		{"no match", "contact", "yok böyle biri", []string{}},
		{"group by name", "group", "is ekibi", []string{grpB}},
		{"group fold", "group", "AİLE", []string{grpA}},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			items, total, err := s.ListChats(ctx, ChatsQuery{Kind: tc.kind, Query: tc.query, ExcludeIDs: []string{pnSelf}})
			if err != nil {
				t.Fatal(err)
			}
			if !equalStrings(chatIDs(items), tc.want) || total != len(tc.want) {
				t.Fatalf("query %q = %v (total %d), want %v", tc.query, chatIDs(items), total, tc.want)
			}
		})
	}
}

func TestSetPushNameAndUpsertPreservesIt(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	id := "905321999999@s.whatsapp.net"

	for _, bad := range []string{"", "  ", ".", "..", "-", "_"} {
		if changed, err := s.SetPushName(ctx, id, bad); err != nil || changed {
			t.Fatalf("SetPushName(%q) = (%v, %v), want no-op", bad, changed, err)
		}
	}
	if _, err := s.GetContact(ctx, id); err == nil {
		t.Fatal("meaningless push names must not create a contact row")
	}

	if changed, err := s.SetPushName(ctx, id, "Mert"); err != nil || !changed {
		t.Fatalf("SetPushName new = (%v, %v)", changed, err)
	}
	if changed, _ := s.SetPushName(ctx, id, "Mert"); changed {
		t.Fatal("unchanged push name must not report a change")
	}
	if changed, _ := s.SetPushName(ctx, id, "Mert B."); !changed {
		t.Fatal("changed push name must report a change")
	}
	c, err := s.GetContact(ctx, id)
	if err != nil || c.PushName != "Mert B." || c.Name != "" || c.IsSaved {
		t.Fatalf("contact = %+v err=%v", c, err)
	}

	// Address-book sync without a push name keeps the learned one; a saved
	// name then makes it saved, and search finds both.
	if err := s.UpsertContacts(ctx, []model.Contact{{ID: id, Name: "Mert Bey"}}); err != nil {
		t.Fatal(err)
	}
	c, _ = s.GetContact(ctx, id)
	if c.PushName != "Mert B." || c.Name != "Mert Bey" || !c.IsSaved {
		t.Fatalf("after sync = %+v", c)
	}
	items, _, _ := s.ListChats(ctx, ChatsQuery{Kind: "contact", Query: "mert b"})
	if len(items) != 1 || items[0].Title != "Mert Bey" {
		t.Fatalf("search after sync = %+v", items)
	}
}

func TestMigrationV2CleansLegacyNames(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	// Simulate pre-v2 rows (name == push name / phone fallback), then re-run the cleanup statement.
	for _, row := range [][]any{
		{"905321000010@s.whatsapp.net", "Push Adı", "Push Adı"},
		{"905321000011@s.whatsapp.net", "905321000011", ""},
		{"905321000012@s.whatsapp.net", "Gerçek Ad", "Başka"},
	} {
		if _, err := s.db.ExecContext(ctx, `INSERT INTO contacts(jid, name, push_name, search_name, is_group, updated_at) VALUES (?, ?, ?, '', 0, 1)`, row...); err != nil {
			t.Fatal(err)
		}
	}
	for _, stmt := range migrations[1].stmts[1:] {
		if _, err := s.db.ExecContext(ctx, stmt); err != nil {
			t.Fatal(err)
		}
	}
	want := map[string]string{
		"905321000010@s.whatsapp.net": "",
		"905321000011@s.whatsapp.net": "",
		"905321000012@s.whatsapp.net": "Gerçek Ad",
	}
	for id, name := range want {
		c, err := s.GetContact(ctx, id)
		if err != nil || c.Name != name {
			t.Fatalf("%s name = %q (err %v), want %q", id, c.Name, err, name)
		}
	}
}

func TestGroupPulse(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()

	// Extra heat: two more Aile sessions on Monday 10:xx so (Mon, 10) is busiest.
	seedSession(t, s, "g5", grpA, pnCivi, true, model.SessionAbandoned, "", chatBase.Add(30*time.Minute), 1000)
	seedSession(t, s, "g6", grpA, pnCivi, true, model.SessionSent, "", chatBase.Add(31*time.Minute), 1000)
	// One on Wednesday 23:30 in UTC+3 == Wednesday 20:30 UTC.
	wed := time.Date(2026, time.November, 25, 20, 30, 0, 0, time.UTC)
	seedSession(t, s, "g7", grpA, pnAli, true, model.SessionAbandoned, "", wed, 1000)

	extra := []model.Contact{
		{ID: pnAli, Name: "Ali Veli"}, // already active -> not duplicated
		{ID: pnBare},                  // silent member, unsaved
		{ID: "905321000020@s.whatsapp.net", Name: "Ayşe Hanım"}, // silent member, saved
		{ID: pnSelf, Name: "Ben"},                               // self -> excluded
		{ID: grpB, IsGroup: true},                               // not a person -> ignored
	}
	istanbul := time.FixedZone("TRT", 3*3600)
	p, err := s.GroupPulse(ctx, grpA, istanbul, extra, []string{pnSelf})
	if err != nil {
		t.Fatal(err)
	}

	if p.Group.ID != grpA || p.Group.Title != "Aile" || p.Group.Subtitle != "12 üye" || p.Group.Mode != model.ModeAll {
		t.Fatalf("group = %+v", p.Group)
	}
	if p.Group.Total != 6 || p.Group.Ghost != 4 {
		t.Fatalf("group counts = %+v", p.Group)
	}

	// Live: only the composing session.
	if len(p.Live) != 1 || p.Live[0].ID != "g4" || p.Live[0].SenderTitle != "Ali Veli" || p.Live[0].ChatTitle != "Aile" {
		t.Fatalf("live = %+v", p.Live)
	}

	// Leaders: ghost>0, desc, max 5: Ali (g1, g7 = 2), Zeki (g2 = 1), Çiğdem (g5 = 1).
	if len(p.Leaders) != 3 || p.Leaders[0].ID != pnAli || p.Leaders[0].Ghost != 2 {
		t.Fatalf("leaders = %+v", p.Leaders)
	}
	for i, l := range p.Leaders {
		if l.Ghost <= 0 {
			t.Fatalf("leader %d has no ghost: %+v", i, l)
		}
	}
	// Members: active first (by total desc), then silent ones; self and groups out, no dupes.
	var ids []string
	for _, m := range p.Members {
		ids = append(ids, m.ID)
	}
	if len(ids) != 5 || ids[0] != pnAli || ids[1] != pnCivi || ids[2] != pnPush {
		t.Fatalf("members = %v", ids)
	}
	if ids[3] != pnBare || ids[4] != "905321000020@s.whatsapp.net" {
		t.Fatalf("silent members order = %v", ids[3:])
	}
	byID := map[string]model.MemberStat{}
	for _, m := range p.Members {
		byID[m.ID] = m
	}
	ali := byID[pnAli]
	if ali.Total != 3 || ali.Ghost != 2 || ali.Sent != 0 || ali.Title != "Ali Veli" || !ali.IsSaved || ali.LastActivityAt == nil {
		t.Fatalf("ali member = %+v", ali)
	}
	if byID[pnPush].Mode != model.ModeOff {
		t.Fatalf("participant rule mode = %q", byID[pnPush].Mode)
	}
	if byID[pnAli].Mode != "" {
		t.Fatalf("contact rule must not leak into participant mode: %q", byID[pnAli].Mode)
	}
	silent := byID[pnBare]
	if silent.Total != 0 || silent.LastActivityAt != nil || silent.Title != "+90 532 100 00 04" || silent.Subtitle != "Rehberde kayıtlı değil" {
		t.Fatalf("silent member = %+v", silent)
	}
	if byID["905321000020@s.whatsapp.net"].Title != "Ayşe Hanım" {
		t.Fatalf("extra saved title = %+v", byID["905321000020@s.whatsapp.net"])
	}

	// Heatmap in UTC+3: Monday 10:00..10:31 UTC -> 13h; Wednesday 20:30 UTC -> Wednesday 23h.
	sum := 0
	for d := range p.Heatmap {
		for h := range p.Heatmap[d] {
			sum += p.Heatmap[d][h]
		}
	}
	if sum != 6 {
		t.Fatalf("heatmap sum = %d, want 6", sum)
	}
	// g1 m10, g2 m12, g4 m20, g5 m30, g6 m31 -> Monday 13h (5 sessions).
	if p.Heatmap[0][13] != 5 {
		t.Fatalf("heatmap[Mon][13] = %d, want 5", p.Heatmap[0][13])
	}
	if p.Heatmap[2][23] != 1 { // Wednesday (index 2) 23:30 local
		t.Fatalf("heatmap[Wed][23] = %d, want 1", p.Heatmap[2][23])
	}
	if p.Busiest == nil || p.Busiest.Day != 0 || p.Busiest.Hour != 13 {
		t.Fatalf("busiest = %+v", p.Busiest)
	}
}

func TestGroupPulseEmptyAndUnknownGroup(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()

	p, err := s.GroupPulse(ctx, grpC, time.UTC, nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	if p.Group.Title != "Sessiz Grup" || p.Busiest != nil || len(p.Live) != 0 || len(p.Leaders) != 0 || len(p.Members) != 0 {
		t.Fatalf("empty pulse = %+v", p)
	}

	p, err = s.GroupPulse(ctx, "120363999999@g.us", time.UTC, nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	if p.Group.Title != "Grup" || p.Group.ID != "120363999999@g.us" {
		t.Fatalf("unknown group pulse = %+v", p.Group)
	}
	if _, err := s.GroupPulse(ctx, " ", time.UTC, nil, nil); err == nil {
		t.Fatal("expected error for blank group id")
	}
}

func TestSessionRowTitles(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()
	tests := []struct {
		id                     string
		chatTitle, senderTitle string
		senderSubtitle         string
	}{
		{"d1", "Ali Veli", "Ali Veli", "+90 532 100 00 01"},
		{"d4", "~ Zeki", "~ Zeki", "+90 532 100 00 03 · Rehberde kayıtlı değil"},
		{"d5", "+90 532 100 00 05", "+90 532 100 00 05", "Rehberde kayıtlı değil"},
		{"d6", "Gizli numara", "Gizli numara", "Numara gizli"},
		{"g2", "Aile", "~ Zeki", "+90 532 100 00 03 · Rehberde kayıtlı değil"},
	}
	for _, tc := range tests {
		r, err := s.GetSession(ctx, tc.id)
		if err != nil {
			t.Fatal(err)
		}
		if r.ChatTitle != tc.chatTitle || r.SenderTitle != tc.senderTitle || r.SenderSubtitle != tc.senderSubtitle ||
			r.ChatName != r.ChatTitle || r.SenderName != r.SenderTitle {
			t.Errorf("%s = %+v", tc.id, r)
		}
	}
}

func TestGetChat(t *testing.T) {
	s := seedChats(t)
	ctx := context.Background()

	t.Run("saved contact matches ListChats", func(t *testing.T) {
		got, err := s.GetChat(ctx, pnAli)
		if err != nil {
			t.Fatal(err)
		}
		if got.ID != pnAli || got.IsGroup || got.Title != "Ali Veli" || got.Subtitle != "+90 532 100 00 01" ||
			!got.IsSaved || got.SavedName != "Ali Veli" || got.Phone != "905321000001" {
			t.Fatalf("saved identity = %+v", got)
		}
		if got.Total != 2 || got.Ghost != 1 || got.Sent != 1 || got.Audio != 1 ||
			got.LastState != model.SessionSent || got.LastActivityAt == nil ||
			*got.LastActivityAt != chatBase.Add(5*time.Minute).UnixMilli() ||
			got.Mode != model.ModeLog || !got.VIP {
			t.Fatalf("saved aggregates/rule = %+v", got)
		}
	})

	t.Run("unsaved with pushName", func(t *testing.T) {
		got, err := s.GetChat(ctx, pnPush)
		if err != nil {
			t.Fatal(err)
		}
		if got.Title != "~ Zeki" || got.Subtitle != "+90 532 100 00 03 · Rehberde kayıtlı değil" ||
			got.IsSaved || got.SavedName != "" || got.PushName != "Zeki" || got.Phone != "905321000003" ||
			got.Total != 1 || got.Ghost != 0 || got.Sent != 1 || got.Audio != 0 {
			t.Fatalf("unsaved+push = %+v", got)
		}
	})

	t.Run("completely unknown phone number", func(t *testing.T) {
		const unknownPN = "905329998877@s.whatsapp.net"
		got, err := s.GetChat(ctx, unknownPN)
		if err != nil {
			t.Fatal(err)
		}
		if got.ID != unknownPN || got.IsGroup || got.Title != "+90 532 999 88 77" ||
			got.Subtitle != "Rehberde kayıtlı değil" || got.IsSaved || got.SavedName != "" ||
			got.PushName != "" || got.Phone != "905329998877" ||
			got.Total != 0 || got.Ghost != 0 || got.Sent != 0 || got.Audio != 0 ||
			got.LastActivityAt != nil || got.LastTypedMs != nil || got.LastState != "" || got.LastSenderTitle != "" {
			t.Fatalf("unknown PN = %+v", got)
		}
	})

	t.Run("LID known and unknown", func(t *testing.T) {
		got, err := s.GetChat(ctx, lidSess)
		if err != nil {
			t.Fatal(err)
		}
		if got.Title != "Gizli numara" || got.Subtitle != "Numara gizli" || got.Phone != "" || got.Total != 1 || got.Ghost != 1 {
			t.Fatalf("active LID = %+v", got)
		}

		const unknownLID = "777888@lid"
		got, err = s.GetChat(ctx, unknownLID)
		if err != nil {
			t.Fatal(err)
		}
		if got.ID != unknownLID || got.Title != "Gizli numara" || got.Subtitle != "Numara gizli" || got.Total != 0 {
			t.Fatalf("unknown LID = %+v", got)
		}
	})

	t.Run("self account is returned", func(t *testing.T) {
		got, err := s.GetChat(ctx, pnSelf)
		if err != nil {
			t.Fatal(err)
		}
		if got.ID != pnSelf || got.Title != "Ben" || !got.IsSaved || got.Total != 0 {
			t.Fatalf("self = %+v", got)
		}
	})

	t.Run("known and unknown group", func(t *testing.T) {
		got, err := s.GetChat(ctx, grpA)
		if err != nil {
			t.Fatal(err)
		}
		if !got.IsGroup || got.Title != "Aile" || got.Subtitle != "12 üye" || got.MemberCount != 12 ||
			got.Total != 3 || got.Ghost != 2 || got.Audio != 1 || got.Mode != model.ModeAll ||
			got.LastSenderTitle != "Ali Veli" || got.LastState != model.SessionComposing {
			t.Fatalf("group = %+v", got)
		}

		const unknownGrp = "120363999888@g.us"
		got, err = s.GetChat(ctx, unknownGrp)
		if err != nil {
			t.Fatal(err)
		}
		if !got.IsGroup || got.Title != "Grup" || got.Subtitle != "Grup" || got.Total != 0 || got.LastSenderTitle != "" {
			t.Fatalf("unknown group = %+v", got)
		}
	})

	t.Run("invalid ids", func(t *testing.T) {
		for _, bad := range []string{
			"",
			"   ",
			"bogus",
			"905321000001",
			"@s.whatsapp.net",
			"123@",
			":1@s.whatsapp.net",
			"123@unknown.org",
			"status@broadcast",
			" 905321000001@s.whatsapp.net",
			"a@b@s.whatsapp.net",
		} {
			if _, err := s.GetChat(ctx, bad); !errors.Is(err, ErrInvalidInput) {
				t.Errorf("GetChat(%q) err = %v, want ErrInvalidInput", bad, err)
			}
		}
	})
}

func TestContactsDMOnlyExcludesGroupTypers(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)

	const (
		pnBoth        = "905321110001@s.whatsapp.net"
		pnDMOnly      = "905321110002@s.whatsapp.net"
		pnGrpOnly     = "905321110003@s.whatsapp.net" // saved, but only typed in a group
		pnGrpOnlyBare = "905321110004@s.whatsapp.net" // unsaved, no push, only typed in a group
		grp           = "120363111001@g.us"
	)

	if err := s.UpsertContacts(ctx, []model.Contact{
		{ID: pnBoth, Name: "Hem DM Hem Grup"},
		{ID: pnDMOnly, Name: "Yalnız DM"},
		{ID: pnGrpOnly, Name: "Yalnız Grup"},
		{ID: pnGrpOnlyBare},
		{ID: grp, Name: "Proje Grubu", IsGroup: true, MemberCount: 4},
	}); err != nil {
		t.Fatal(err)
	}

	m := func(n int) time.Time { return chatBase.Add(time.Duration(n) * time.Minute) }
	// DM sessions: pnDMOnly at m(2), pnBoth at m(1).
	seedSession(t, s, "dm1", pnBoth, pnBoth, false, model.SessionSent, "", m(1), 1500)
	seedSession(t, s, "dm2", pnDMOnly, pnDMOnly, false, model.SessionAbandoned, model.MediaAudio, m(2), 2500)
	// Group sessions (newer than DM): pnBoth at m(10), pnGrpOnly at m(11), pnGrpOnlyBare at m(12).
	seedSession(t, s, "gr1", grp, pnBoth, true, model.SessionAbandoned, model.MediaAudio, m(10), 4000)
	seedSession(t, s, "gr2", grp, pnGrpOnly, true, model.SessionAbandoned, "", m(11), 3000)
	seedSession(t, s, "gr3", grp, pnGrpOnlyBare, true, model.SessionSent, "", m(12), 2000)

	// 1. chats.list{kind:"contact", activeOnly:true} includes only DM typers.
	active, total, err := s.ListChats(ctx, ChatsQuery{Kind: "contact", ActiveOnly: true})
	if err != nil {
		t.Fatal(err)
	}
	if !equalStrings(chatIDs(active), []string{pnDMOnly, pnBoth}) || total != 2 {
		t.Fatalf("active contacts = %v total=%d, want [%s %s] total=2", chatIDs(active), total, pnDMOnly, pnBoth)
	}
	if active[1].ID != pnBoth || active[1].Total != 1 || active[1].Ghost != 0 || active[1].Sent != 1 || active[1].Audio != 0 ||
		active[1].LastState != model.SessionSent || active[1].LastActivityAt == nil ||
		*active[1].LastActivityAt != m(1).UnixMilli() {
		t.Fatalf("pnBoth summary leaked group session = %+v", active[1])
	}

	// 2. chats.list{kind:"contact", activeOnly:false} lists saved pnGrpOnly with zero DM counts, excludes bare group-only contact.
	all, total, err := s.ListChats(ctx, ChatsQuery{Kind: "contact", ActiveOnly: false})
	if err != nil {
		t.Fatal(err)
	}
	if !equalStrings(chatIDs(all), []string{pnDMOnly, pnBoth, pnGrpOnly}) || total != 3 {
		t.Fatalf("all contacts = %v total=%d, want [%s %s %s] total=3", chatIDs(all), total, pnDMOnly, pnBoth, pnGrpOnly)
	}
	grpOnlySum := all[2]
	if grpOnlySum.Total != 0 || grpOnlySum.Ghost != 0 || grpOnlySum.Sent != 0 || grpOnlySum.Audio != 0 ||
		grpOnlySum.LastActivityAt != nil || grpOnlySum.LastState != "" {
		t.Fatalf("group-only contact must have zero DM counts: %+v", grpOnlySum)
	}

	// 3. GetChat reflects DM-only counts as well.
	gotGrpOnly, err := s.GetChat(ctx, pnGrpOnly)
	if err != nil {
		t.Fatal(err)
	}
	if gotGrpOnly.Total != 0 || gotGrpOnly.Ghost != 0 || gotGrpOnly.Sent != 0 || gotGrpOnly.LastActivityAt != nil || gotGrpOnly.LastState != "" {
		t.Fatalf("GetChat(group-only) = %+v", gotGrpOnly)
	}
	gotBoth, err := s.GetChat(ctx, pnBoth)
	if err != nil {
		t.Fatal(err)
	}
	if gotBoth.Total != 1 || gotBoth.Sent != 1 || gotBoth.Ghost != 0 || gotBoth.LastState != model.SessionSent ||
		gotBoth.LastActivityAt == nil || *gotBoth.LastActivityAt != m(1).UnixMilli() {
		t.Fatalf("GetChat(both) = %+v", gotBoth)
	}

	// 4. GroupPulse member stats still count all group sessions unchanged.
	pulse, err := s.GroupPulse(ctx, grp, time.UTC, nil, nil)
	if err != nil {
		t.Fatal(err)
	}
	if pulse.Group.Total != 3 || pulse.Group.Ghost != 2 || pulse.Group.Sent != 1 || len(pulse.Members) != 3 {
		t.Fatalf("pulse group/members = %+v / %+v", pulse.Group, pulse.Members)
	}
	memByID := map[string]model.MemberStat{}
	for _, mem := range pulse.Members {
		memByID[mem.ID] = mem
	}
	if memByID[pnGrpOnly].Ghost != 1 || memByID[pnGrpOnly].Total != 1 ||
		memByID[pnGrpOnlyBare].Sent != 1 || memByID[pnBoth].Ghost != 1 || memByID[pnBoth].Audio != 1 {
		t.Fatalf("pulse member stats = %+v", memByID)
	}

	// 5. ContactStats counts DM sessions only.
	stGrpOnly, err := s.ContactStats(ctx, pnGrpOnly, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if stGrpOnly.Total != 0 || stGrpOnly.Ghost != 0 || stGrpOnly.LastSeenTypingAt != nil {
		t.Fatalf("ContactStats(group-only) = %+v", stGrpOnly)
	}
	stBoth, err := s.ContactStats(ctx, pnBoth, time.UTC)
	if err != nil {
		t.Fatal(err)
	}
	if stBoth.Total != 1 || stBoth.Sent != 1 || stBoth.Ghost != 0 || stBoth.Audio != 0 || stBoth.LongestTypedMs != 1500 {
		t.Fatalf("ContactStats(both) = %+v", stBoth)
	}
}
