package store

import (
	"context"
	"encoding/json"
	"errors"
	"path/filepath"
	"slices"
	"strings"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func openTestStore(t *testing.T) (*Store, string) {
	t.Helper()
	dbPath := filepath.Join(t.TempDir(), "sub", "app.db")
	s, err := Open(context.Background(), dbPath)
	if err != nil {
		t.Fatalf("Open: %v", err)
	}
	t.Cleanup(func() {
		if err := s.Close(); err != nil {
			t.Errorf("Close: %v", err)
		}
	})
	return s, dbPath
}

func fixedTime(year int, month time.Month, day, hour, min, sec int, loc *time.Location) time.Time {
	return time.Date(year, month, day, hour, min, sec, 0, loc)
}

func ptrTime(t time.Time) *time.Time {
	u := t.UTC()
	return &u
}

func TestOpenMigrationsAndDSN(t *testing.T) {
	RegisterDriver()
	RegisterDriver() // idempotent

	dsn := DSN("/tmp/app.db")
	wantDSN := "file:/tmp/app.db?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)&_pragma=temp_store(2)"
	if dsn != wantDSN {
		t.Fatalf("DSN = %q, want %q", dsn, wantDSN)
	}

	ctx := context.Background()
	s, dbPath := openTestStore(t)

	// Verify WAL mode and foreign_keys pragma.
	var journalMode string
	if err := s.db.QueryRowContext(ctx, `PRAGMA journal_mode`).Scan(&journalMode); err != nil {
		t.Fatalf("PRAGMA journal_mode: %v", err)
	}
	if !strings.EqualFold(journalMode, "wal") {
		t.Fatalf("journal_mode = %q, want wal", journalMode)
	}

	var fk int
	if err := s.db.QueryRowContext(ctx, `PRAGMA foreign_keys`).Scan(&fk); err != nil {
		t.Fatalf("PRAGMA foreign_keys: %v", err)
	}
	if fk != 1 {
		t.Fatalf("foreign_keys = %d, want 1", fk)
	}

	var version int
	if err := s.db.QueryRowContext(ctx, `SELECT MAX(version) FROM schema_version`).Scan(&version); err != nil {
		t.Fatalf("schema_version: %v", err)
	}
	if version != len(migrations) {
		t.Fatalf("schema_version = %d, want %d", version, len(migrations))
	}

	// Reopening the same DB must be idempotent.
	if err := s.Close(); err != nil {
		t.Fatalf("Close: %v", err)
	}
	s2, err := Open(ctx, dbPath)
	if err != nil {
		t.Fatalf("reopen: %v", err)
	}
	if err := s2.Close(); err != nil {
		t.Fatalf("Close reopened: %v", err)
	}
}

func TestSessionsUpsertGetFiltersSearchAndPagination(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	base := fixedTime(2026, time.November, 20, 12, 0, 0, time.UTC)

	contacts := []model.Contact{
		{ID: "905321112233@s.whatsapp.net", Name: "Şükrü Yılmaz", PushName: "Sukru"},
		{ID: "905334445566@s.whatsapp.net", Name: "", PushName: "IŞIK"},
		{ID: "905351234567@s.whatsapp.net", Name: "", PushName: ""}, // phone fallback
		{ID: "123456789@lid", Name: "", PushName: ""},               // LID -> Bilinmeyen
		{ID: "120363000111@g.us", Name: "İstanbul Ekibi", IsGroup: true},
	}
	if err := s.UpsertContacts(ctx, contacts); err != nil {
		t.Fatalf("UpsertContacts: %v", err)
	}

	sessions := []model.Session{
		{
			ID:           "s1",
			ChatID:       "905321112233@s.whatsapp.net",
			SenderID:     "905321112233@s.whatsapp.net",
			Media:        model.MediaText,
			StartedAt:    base.Add(1 * time.Minute),
			LastSignalAt: base.Add(1*time.Minute + 5*time.Second),
			PausedAt:     ptrTime(base.Add(1*time.Minute + 5*time.Second)),
			EndedAt:      ptrTime(base.Add(1*time.Minute + 11*time.Second)),
			Signals:      3,
			TypedMs:      5000,
			State:        model.SessionAbandoned,
			Reason:       model.ReasonPaused,
			Notified:     true,
		},
		{
			ID:           "s2",
			ChatID:       "905334445566@s.whatsapp.net",
			SenderID:     "905334445566@s.whatsapp.net",
			Media:        model.MediaAudio,
			StartedAt:    base.Add(2 * time.Minute),
			LastSignalAt: base.Add(2*time.Minute + 8*time.Second),
			EndedAt:      ptrTime(base.Add(2*time.Minute + 9*time.Second)),
			Signals:      2,
			TypedMs:      8000,
			State:        model.SessionSent,
			Notified:     true,
		},
		{
			ID:           "s3",
			ChatID:       "905351234567@s.whatsapp.net",
			SenderID:     "905351234567@s.whatsapp.net",
			Media:        model.MediaMixed,
			StartedAt:    base.Add(3 * time.Minute),
			LastSignalAt: base.Add(3*time.Minute + 4*time.Second),
			Signals:      2,
			TypedMs:      4000,
			State:        model.SessionComposing,
		},
		{
			ID:           "s4",
			ChatID:       "120363000111@g.us",
			SenderID:     "123456789@lid",
			IsGroup:      true,
			Media:        model.MediaText,
			StartedAt:    base.Add(4 * time.Minute),
			LastSignalAt: base.Add(4*time.Minute + 2*time.Second),
			PausedAt:     ptrTime(base.Add(4*time.Minute + 2*time.Second)),
			Signals:      1,
			TypedMs:      2000,
			State:        model.SessionPaused,
		},
		{
			ID:           "s5",
			ChatID:       "120363000111@g.us",
			SenderID:     "905321112233@s.whatsapp.net",
			IsGroup:      true,
			Media:        model.MediaText,
			StartedAt:    base.Add(5 * time.Minute),
			LastSignalAt: base.Add(5*time.Minute + 1*time.Second),
			EndedAt:      ptrTime(base.Add(5*time.Minute + 7*time.Second)),
			Signals:      1,
			TypedMs:      1000,
			State:        model.SessionBlip,
			Reason:       model.ReasonPaused,
		},
	}
	for _, sess := range sessions {
		if err := s.UpsertSession(ctx, sess); err != nil {
			t.Fatalf("UpsertSession %s: %v", sess.ID, err)
		}
	}

	// GetSession: not found
	if _, err := s.GetSession(ctx, "missing"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("GetSession missing err = %v, want ErrNotFound", err)
	}

	// Title resolution (model.Describe): saved name -> "~ push" -> phone -> LID "Gizli numara"
	cases := []struct {
		id         string
		chatName   string
		senderName string
	}{
		{"s1", "Şükrü Yılmaz", "Şükrü Yılmaz"},
		{"s2", "~ IŞIK", "~ IŞIK"},
		{"s3", "+90 535 123 45 67", "+90 535 123 45 67"},
		{"s4", "İstanbul Ekibi", "Gizli numara"},
		{"s5", "İstanbul Ekibi", "Şükrü Yılmaz"},
	}
	for _, tc := range cases {
		got, err := s.GetSession(ctx, tc.id)
		if err != nil {
			t.Fatalf("GetSession %s: %v", tc.id, err)
		}
		if got.ChatName != tc.chatName || got.SenderName != tc.senderName {
			t.Errorf("session %s names = (%q, %q), want (%q, %q)",
				tc.id, got.ChatName, got.SenderName, tc.chatName, tc.senderName)
		}
	}

	// Upsert update check (e.g. late message correction abandoned -> sent)
	updated := sessions[0]
	updated.State = model.SessionSent
	updated.Reason = model.ReasonLateMessage
	if err := s.UpsertSession(ctx, updated); err != nil {
		t.Fatalf("UpsertSession update: %v", err)
	}
	got1, err := s.GetSession(ctx, "s1")
	if err != nil {
		t.Fatalf("GetSession updated: %v", err)
	}
	if got1.State != model.SessionSent || got1.Reason != model.ReasonLateMessage {
		t.Fatalf("updated s1 = (%q, %q), want (sent, late_message)", got1.State, got1.Reason)
	}
	// Restore s1 to abandoned for filter checks below.
	if err := s.UpsertSession(ctx, sessions[0]); err != nil {
		t.Fatalf("UpsertSession restore: %v", err)
	}

	// Filters
	filterExpect := map[string][]string{
		"all":    {"s5", "s4", "s3", "s2", "s1"},
		"live":   {"s4", "s3"},
		"ghost":  {"s1"},
		"sent":   {"s2"},
		"audio":  {"s3", "s2"},
		"groups": {"s5", "s4"},
	}
	for filter, wantIDs := range filterExpect {
		items, next, err := s.ListSessions(ctx, ListQuery{Filter: filter})
		if err != nil {
			t.Fatalf("ListSessions filter=%s: %v", filter, err)
		}
		if next != nil {
			t.Fatalf("ListSessions filter=%s nextBefore = %v, want nil", filter, next)
		}
		gotIDs := sessionIDs(items)
		if !slices.Equal(gotIDs, wantIDs) {
			t.Errorf("filter=%s ids = %v, want %v", filter, gotIDs, wantIDs)
		}
	}

	if _, _, err := s.ListSessions(ctx, ListQuery{Filter: "bogus"}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("invalid filter err = %v, want ErrInvalidInput", err)
	}

	// Turkish accent-insensitive search
	searchCases := []struct {
		query   string
		wantIDs []string
	}{
		{"sukru", []string{"s5", "s1"}},
		{"ŞÜKRÜ", []string{"s5", "s1"}},
		{"ışık", []string{"s2"}},
		{"IŞIK", []string{"s2"}},
		{"isik", []string{"s2"}},
		{"istanbul", []string{"s5", "s4"}},
		{"İSTANBUL", []string{"s5", "s4"}},
		{"535 123", []string{"s3"}},
		{"%", []string{}}, // LIKE wildcard must be escaped
	}
	for _, tc := range searchCases {
		items, _, err := s.ListSessions(ctx, ListQuery{Query: tc.query})
		if err != nil {
			t.Fatalf("ListSessions query=%q: %v", tc.query, err)
		}
		if got := sessionIDs(items); !slices.Equal(got, tc.wantIDs) {
			t.Errorf("query=%q ids = %v, want %v", tc.query, got, tc.wantIDs)
		}
	}

	// Cursor pagination (5 items, limit=2 -> 2 + 2 + 1)
	page1, next1, err := s.ListSessions(ctx, ListQuery{Limit: 2})
	if err != nil {
		t.Fatalf("page1: %v", err)
	}
	if !slices.Equal(sessionIDs(page1), []string{"s5", "s4"}) || next1 == nil || !next1.Equal(page1[1].StartedAt) {
		t.Fatalf("page1 ids=%v next=%v", sessionIDs(page1), next1)
	}

	page2, next2, err := s.ListSessions(ctx, ListQuery{Before: *next1, Limit: 2})
	if err != nil {
		t.Fatalf("page2: %v", err)
	}
	if !slices.Equal(sessionIDs(page2), []string{"s3", "s2"}) || next2 == nil || !next2.Equal(page2[1].StartedAt) {
		t.Fatalf("page2 ids=%v next=%v", sessionIDs(page2), next2)
	}

	page3, next3, err := s.ListSessions(ctx, ListQuery{Before: *next2, Limit: 2})
	if err != nil {
		t.Fatalf("page3: %v", err)
	}
	if !slices.Equal(sessionIDs(page3), []string{"s1"}) || next3 != nil {
		t.Fatalf("page3 ids=%v next=%v", sessionIDs(page3), next3)
	}

	// ChatID / SenderID filters
	byChat, _, err := s.ListSessions(ctx, ListQuery{ChatID: "120363000111@g.us"})
	if err != nil {
		t.Fatalf("byChat: %v", err)
	}
	if !slices.Equal(sessionIDs(byChat), []string{"s5", "s4"}) {
		t.Fatalf("byChat = %v", sessionIDs(byChat))
	}
	bySender, _, err := s.ListSessions(ctx, ListQuery{SenderID: "905321112233@s.whatsapp.net"})
	if err != nil {
		t.Fatalf("bySender: %v", err)
	}
	if !slices.Equal(sessionIDs(bySender), []string{"s5", "s1"}) {
		t.Fatalf("bySender = %v", sessionIDs(bySender))
	}

	// DeleteSessions by ID and all
	delN, err := s.DeleteSessions(ctx, []string{"s1", "s2"}, false)
	if err != nil || delN != 2 {
		t.Fatalf("DeleteSessions ids = (%d, %v), want (2, nil)", delN, err)
	}
	delAll, err := s.DeleteSessions(ctx, nil, true)
	if err != nil || delAll != 3 {
		t.Fatalf("DeleteSessions all = (%d, %v), want (3, nil)", delAll, err)
	}
}

func TestCloseDanglingAndPrune(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	base := fixedTime(2026, time.November, 1, 10, 0, 0, time.UTC)

	seed := []model.Session{
		{ID: "open1", ChatID: "a@s.whatsapp.net", SenderID: "a@s.whatsapp.net", StartedAt: base, LastSignalAt: base, Signals: 1, State: model.SessionComposing},
		{ID: "open2", ChatID: "b@s.whatsapp.net", SenderID: "b@s.whatsapp.net", StartedAt: base.Add(24 * time.Hour), LastSignalAt: base.Add(24 * time.Hour), Signals: 1, State: model.SessionPaused},
		{ID: "closed", ChatID: "c@s.whatsapp.net", SenderID: "c@s.whatsapp.net", StartedAt: base.Add(48 * time.Hour), LastSignalAt: base.Add(48 * time.Hour), EndedAt: ptrTime(base.Add(48*time.Hour + time.Minute)), Signals: 2, State: model.SessionAbandoned, Reason: model.ReasonTimeout},
	}
	for _, sess := range seed {
		if err := s.UpsertSession(ctx, sess); err != nil {
			t.Fatalf("UpsertSession: %v", err)
		}
	}

	closeAt := base.Add(72 * time.Hour)
	closedN, err := s.CloseDanglingSessions(ctx, closeAt)
	if err != nil || closedN != 2 {
		t.Fatalf("CloseDanglingSessions = (%d, %v), want (2, nil)", closedN, err)
	}

	for _, id := range []string{"open1", "open2"} {
		row, err := s.GetSession(ctx, id)
		if err != nil {
			t.Fatalf("GetSession %s: %v", id, err)
		}
		if row.State != model.SessionUnknown || row.Reason != model.ReasonDisconnect || row.EndedAt == nil || !row.EndedAt.Equal(closeAt) {
			t.Fatalf("dangling %s = state:%q reason:%q endedAt:%v", id, row.State, row.Reason, row.EndedAt)
		}
	}
	closedRow, err := s.GetSession(ctx, "closed")
	if err != nil {
		t.Fatalf("GetSession closed: %v", err)
	}
	if closedRow.State != model.SessionAbandoned || closedRow.Reason != model.ReasonTimeout {
		t.Fatalf("closed row mutated: %+v", closedRow)
	}

	// Prune strictly older than base+48h (removes open1 and open2, keeps closed)
	pruned, err := s.Prune(ctx, base.Add(48*time.Hour))
	if err != nil || pruned != 2 {
		t.Fatalf("Prune = (%d, %v), want (2, nil)", pruned, err)
	}
	remaining, _, err := s.ListSessions(ctx, ListQuery{})
	if err != nil {
		t.Fatalf("ListSessions after prune: %v", err)
	}
	if !slices.Equal(sessionIDs(remaining), []string{"closed"}) {
		t.Fatalf("remaining = %v, want [closed]", sessionIDs(remaining))
	}
}

func TestOverviewAndContactStatsTimezones(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)

	ist := time.FixedZone("Europe/Istanbul", 3*3600)
	ny := time.FixedZone("America/New_York", -5*3600)

	// Reference time: Monday 2026-11-23 01:00 UTC
	// - In Istanbul (+03:00): Monday 2026-11-23 04:00
	// - In New York (-05:00): Sunday 2026-11-22 20:00
	now := fixedTime(2026, time.November, 23, 1, 0, 0, time.UTC)

	if err := s.UpsertContacts(ctx, []model.Contact{
		{ID: "905301111111@s.whatsapp.net", Name: "Ali"},
		{ID: "905302222222@s.whatsapp.net", PushName: "Veli"},
		{ID: "group1@g.us", Name: "Grup", IsGroup: true},
	}); err != nil {
		t.Fatalf("UpsertContacts: %v", err)
	}

	// Session A: Sunday 2026-11-22 22:30 UTC
	// - Istanbul (+03:00): Monday 2026-11-23 01:30 -> TODAY in Istanbul, Hour=1, Day=0 (Monday)
	// - UTC:               Sunday 2026-11-22 22:30 -> YESTERDAY in UTC, Hour=22, Day=6 (Sunday)
	// - New York (-05:00): Sunday 2026-11-22 17:30 -> TODAY in NY, Hour=17, Day=6 (Sunday)
	tA := fixedTime(2026, time.November, 22, 22, 30, 0, time.UTC)
	// Session B: 3 days earlier (2026-11-19 10:00 UTC) -> inside Week, outside Today
	tB := fixedTime(2026, time.November, 19, 10, 0, 0, time.UTC)
	// Session C: 15 days earlier -> outside Week, inside 30-day TopGhosters
	tC := fixedTime(2026, time.November, 8, 10, 0, 0, time.UTC)
	// Session D: 45 days earlier -> outside 30-day TopGhosters
	tD := fixedTime(2026, time.October, 5, 10, 0, 0, time.UTC)

	seed := []model.Session{
		{ID: "a", ChatID: "905301111111@s.whatsapp.net", SenderID: "905301111111@s.whatsapp.net", Media: model.MediaAudio, StartedAt: tA, LastSignalAt: tA.Add(5 * time.Second), Signals: 2, TypedMs: 5000, State: model.SessionAbandoned},
		{ID: "b", ChatID: "group1@g.us", SenderID: "905301111111@s.whatsapp.net", IsGroup: true, Media: model.MediaText, StartedAt: tB, LastSignalAt: tB.Add(15 * time.Second), Signals: 4, TypedMs: 15000, State: model.SessionSent},
		{ID: "c", ChatID: "group1@g.us", SenderID: "905301111111@s.whatsapp.net", IsGroup: true, Media: model.MediaMixed, StartedAt: tC, LastSignalAt: tC.Add(1 * time.Second), Signals: 1, TypedMs: 1000, State: model.SessionBlip},
		{ID: "d", ChatID: "905302222222@s.whatsapp.net", SenderID: "905302222222@s.whatsapp.net", StartedAt: tD, LastSignalAt: tD.Add(3 * time.Second), Signals: 2, TypedMs: 3000, State: model.SessionAbandoned},
	}
	// Add 6 more ghosters inside 30d to verify TopGhosters limit=5 and ordering.
	for i := 1; i <= 6; i++ {
		sender := "90530999000" + string(rune('0'+i)) + "@s.whatsapp.net"
		for k := 0; k < i; k++ {
			id := "g_" + string(rune('0'+i)) + "_" + string(rune('0'+k))
			ts := tC.Add(time.Duration(i*10+k) * time.Minute)
			seed = append(seed, model.Session{
				ID: id, ChatID: sender, SenderID: sender,
				StartedAt: ts, LastSignalAt: ts.Add(2 * time.Second),
				Signals: 2, TypedMs: 2000, State: model.SessionAbandoned,
			})
		}
	}
	for _, sess := range seed {
		if err := s.UpsertSession(ctx, sess); err != nil {
			t.Fatalf("UpsertSession %s: %v", sess.ID, err)
		}
	}

	ovIst, err := s.Overview(ctx, now, ist)
	if err != nil {
		t.Fatalf("Overview ist: %v", err)
	}
	if ovIst.Today != (Counts{Total: 1, Ghost: 1, Sent: 0, Audio: 1}) {
		t.Fatalf("ovIst.Today = %+v, want {1 1 0 1}", ovIst.Today)
	}
	if ovIst.Week != (Counts{Total: 2, Ghost: 1, Sent: 1, Audio: 1}) {
		t.Fatalf("ovIst.Week = %+v, want {2 1 1 1}", ovIst.Week)
	}
	if len(ovIst.TopGhosters) != 5 {
		t.Fatalf("len(TopGhosters) = %d, want 5", len(ovIst.TopGhosters))
	}
	if ovIst.TopGhosters[0].Count != 6 || ovIst.TopGhosters[4].Count != 2 {
		t.Fatalf("TopGhosters counts = %+v", ovIst.TopGhosters)
	}
	// Verify phone formatting on TopGhosters without contact name.
	if ovIst.TopGhosters[0].Name != "+90 530 999 00 06" {
		t.Fatalf("TopGhosters[0].Name = %q, want +90 530 999 00 06", ovIst.TopGhosters[0].Name)
	}

	// Same timestamp in UTC: Session A (22:30 UTC Sunday) is NOT in Today (Monday 00:00 UTC).
	ovUTC, err := s.Overview(ctx, now, time.UTC)
	if err != nil {
		t.Fatalf("Overview utc: %v", err)
	}
	if ovUTC.Today.Total != 0 || ovUTC.Week.Total != 2 {
		t.Fatalf("ovUTC = %+v, want Today.Total=0 Week.Total=2", ovUTC)
	}

	// ContactStats for Ali in Istanbul vs New York (DM sessions only: session a).
	csIst, err := s.ContactStats(ctx, "905301111111@s.whatsapp.net", ist)
	if err != nil {
		t.Fatalf("ContactStats ist: %v", err)
	}
	if csIst.Total != 1 || csIst.Ghost != 1 || csIst.Sent != 0 || csIst.Audio != 1 || csIst.Blip != 0 {
		t.Fatalf("csIst counts = %+v", csIst)
	}
	if csIst.AvgTypedMs != 5000 || csIst.LongestTypedMs != 5000 {
		t.Fatalf("csIst typed = avg:%d longest:%d, want 5000/5000", csIst.AvgTypedMs, csIst.LongestTypedMs)
	}
	if csIst.LastSeenTypingAt == nil || !csIst.LastSeenTypingAt.Equal(tA.Add(5*time.Second)) {
		t.Fatalf("csIst LastSeenTypingAt = %v, want %v", csIst.LastSeenTypingAt, tA.Add(5*time.Second))
	}
	// Session A in Istanbul is Monday 01:30 -> Hour[1] == 1, Day[0] (Monday) == 1.
	if csIst.HourHistogram[1] != 1 || csIst.DayHistogram[0] != 1 {
		t.Fatalf("csIst histograms: hour[1]=%d day[0]=%d", csIst.HourHistogram[1], csIst.DayHistogram[0])
	}

	csNY, err := s.ContactStats(ctx, "905301111111@s.whatsapp.net", ny)
	if err != nil {
		t.Fatalf("ContactStats ny: %v", err)
	}
	// Session A in New York is Sunday 17:30 -> Hour[17] == 1, Day[6] (Sunday) == 1.
	if csNY.HourHistogram[17] != 1 || csNY.DayHistogram[6] != 1 {
		t.Fatalf("csNY histograms: hour[17]=%d day[6]=%d", csNY.HourHistogram[17], csNY.DayHistogram[6])
	}

	// ContactStats for group1@g.us matches chat_id (sessions b & c).
	gs, err := s.ContactStats(ctx, "group1@g.us", time.UTC)
	if err != nil {
		t.Fatalf("ContactStats group: %v", err)
	}
	if gs.Total != 2 || gs.Sent != 1 || gs.Blip != 1 || gs.Audio != 1 {
		t.Fatalf("group stats = %+v", gs)
	}
}

func TestContactsRulesAndLID(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	base := fixedTime(2026, time.November, 25, 9, 0, 0, time.UTC)

	if err := s.UpsertContacts(ctx, []model.Contact{
		{ID: "905321000001@s.whatsapp.net", LID: "111@lid", Name: "Çağrı Öztürk"},
		{ID: "905321000002@s.whatsapp.net", Name: "Ayşe"},
		{ID: "grp@g.us", Name: "Aile Grubu", IsGroup: true},
	}); err != nil {
		t.Fatalf("UpsertContacts: %v", err)
	}

	// LID resolution from UpsertContacts and PutLIDMapping.
	pn, ok, err := s.ResolveLID(ctx, "111@lid")
	if err != nil || !ok || pn != "905321000001@s.whatsapp.net" {
		t.Fatalf("ResolveLID 111@lid = (%q, %v, %v)", pn, ok, err)
	}
	if err := s.PutLIDMapping(ctx, "222@lid", "905321000002@s.whatsapp.net"); err != nil {
		t.Fatalf("PutLIDMapping: %v", err)
	}
	pn, ok, err = s.ResolveLID(ctx, "222@lid")
	if err != nil || !ok || pn != "905321000002@s.whatsapp.net" {
		t.Fatalf("ResolveLID 222@lid = (%q, %v, %v)", pn, ok, err)
	}
	if _, ok, err := s.ResolveLID(ctx, "unknown@lid"); err != nil || ok {
		t.Fatalf("ResolveLID unknown = (%v, %v), want (false, nil)", ok, err)
	}

	// Rules uniqueness on (GroupID, ContactID) + ULID generation + validation.
	if _, err := s.SetRule(ctx, model.Rule{ContactID: "905321000001@s.whatsapp.net", Mode: "invalid"}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("invalid mode err = %v, want ErrInvalidInput", err)
	}
	if _, err := s.SetRule(ctx, model.Rule{Mode: model.ModeGhost}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("empty target err = %v, want ErrInvalidInput", err)
	}

	r1, err := s.SetRule(ctx, model.Rule{
		ContactID: "905321000001@s.whatsapp.net",
		Mode:      model.ModeGhost,
		VIP:       true,
	})
	if err != nil {
		t.Fatalf("SetRule r1: %v", err)
	}
	if len(r1.ID) != 26 {
		t.Fatalf("expected ULID (26 chars), got %q", r1.ID)
	}

	// Upsert same (GroupID, ContactID) keeps ID and updates mode/vip.
	r1Updated, err := s.SetRule(ctx, model.Rule{
		ContactID: "905321000001@s.whatsapp.net",
		Mode:      model.ModeLog,
		VIP:       false,
	})
	if err != nil {
		t.Fatalf("SetRule r1 update: %v", err)
	}
	if r1Updated.ID != r1.ID || r1Updated.Mode != model.ModeLog || r1Updated.VIP {
		t.Fatalf("r1Updated = %+v, want id=%s mode=log vip=false", r1Updated, r1.ID)
	}

	rGroup, err := s.SetRule(ctx, model.Rule{GroupID: "grp@g.us", Mode: model.ModeOff})
	if err != nil {
		t.Fatalf("SetRule group: %v", err)
	}
	rPart, err := s.SetRule(ctx, model.Rule{GroupID: "grp@g.us", ContactID: "905321000002@s.whatsapp.net", Mode: model.ModeAll, VIP: true})
	if err != nil {
		t.Fatalf("SetRule participant: %v", err)
	}

	rules, err := s.ListRules(ctx)
	if err != nil || len(rules) != 3 {
		t.Fatalf("ListRules = (%d, %v), want 3", len(rules), err)
	}

	// Sessions for ghost/recent sorting.
	for i, sess := range []model.Session{
		{ID: "c1", ChatID: "905321000002@s.whatsapp.net", SenderID: "905321000002@s.whatsapp.net", StartedAt: base, LastSignalAt: base, Signals: 2, State: model.SessionAbandoned},
		{ID: "c2", ChatID: "905321000002@s.whatsapp.net", SenderID: "905321000002@s.whatsapp.net", StartedAt: base.Add(time.Minute), LastSignalAt: base.Add(time.Minute), Signals: 2, State: model.SessionAbandoned},
		{ID: "c3", ChatID: "905321000001@s.whatsapp.net", SenderID: "905321000001@s.whatsapp.net", StartedAt: base.Add(5 * time.Minute), LastSignalAt: base.Add(5 * time.Minute), Signals: 2, State: model.SessionAbandoned},
	} {
		if err := s.UpsertSession(ctx, sess); err != nil {
			t.Fatalf("UpsertSession %d: %v", i, err)
		}
	}

	// GetContact populates Phone, LID, GhostCount, Mode, VIP.
	c1, err := s.GetContact(ctx, "905321000001@s.whatsapp.net")
	if err != nil {
		t.Fatalf("GetContact: %v", err)
	}
	if c1.Phone != "905321000001" || !c1.IsSaved || c1.GhostCount != 1 || c1.Mode != model.ModeLog || c1.LID != "111@lid" {
		t.Fatalf("GetContact c1 = %+v", c1)
	}
	if _, err := s.GetContact(ctx, "missing@s.whatsapp.net"); !errors.Is(err, ErrNotFound) {
		t.Fatalf("GetContact missing = %v, want ErrNotFound", err)
	}

	// ListContacts: Kind + Sort + Turkish search + Limit/Offset
	ruled, err := s.ListContacts(ctx, ContactQuery{Kind: "ruled"})
	if err != nil || len(ruled) != 2 {
		t.Fatalf("ListContacts ruled = (%+v, %v), want 2", ruled, err)
	}
	byGhost, err := s.ListContacts(ctx, ContactQuery{Kind: "contact", Sort: "ghost"})
	if err != nil || len(byGhost) != 2 || byGhost[0].ID != "905321000002@s.whatsapp.net" || byGhost[0].GhostCount != 2 {
		t.Fatalf("ListContacts sort=ghost = (%+v, %v)", byGhost, err)
	}
	byRecent, err := s.ListContacts(ctx, ContactQuery{Kind: "contact", Sort: "recent"})
	if err != nil || len(byRecent) != 2 || byRecent[0].ID != "905321000001@s.whatsapp.net" {
		t.Fatalf("ListContacts sort=recent = (%+v, %v)", byRecent, err)
	}
	foundTR, err := s.ListContacts(ctx, ContactQuery{Query: "cagri ozturk"})
	if err != nil || len(foundTR) != 1 || foundTR[0].ID != "905321000001@s.whatsapp.net" {
		t.Fatalf("ListContacts Turkish query = (%+v, %v)", foundTR, err)
	}
	groups, err := s.ListContacts(ctx, ContactQuery{Kind: "group"})
	if err != nil || len(groups) != 1 || groups[0].Mode != model.ModeOff {
		t.Fatalf("ListContacts group = (%+v, %v)", groups, err)
	}
	paged, err := s.ListContacts(ctx, ContactQuery{Kind: "all", Sort: "name", Limit: 1, Offset: 1})
	if err != nil || len(paged) != 1 {
		t.Fatalf("ListContacts limit/offset = (%+v, %v)", paged, err)
	}

	// DeleteRule
	if err := s.DeleteRule(ctx, rPart.ID); err != nil {
		t.Fatalf("DeleteRule: %v", err)
	}
	if err := s.DeleteRule(ctx, rPart.ID); !errors.Is(err, ErrNotFound) {
		t.Fatalf("DeleteRule again = %v, want ErrNotFound", err)
	}
	_ = rGroup
}

func TestSettingsGetAndPatchValidation(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)

	// DefaultSettings when unset.
	got, err := s.GetSettings(ctx)
	if err != nil {
		t.Fatalf("GetSettings default: %v", err)
	}
	def := model.DefaultSettings()
	if got.DefaultDmMode != def.DefaultDmMode || got.RateLimitPer10Min != def.RateLimitPer10Min || got.Language != "tr" {
		t.Fatalf("default settings mismatch: %+v", got)
	}

	// Partial nested patch preserves sibling fields.
	patched, err := s.PatchSettings(ctx, json.RawMessage(`{
		"defaultDmMode": "ghost",
		"quietHours": {"enabled": true, "start": "23:30", "days": [1, 2, 3, 4, 5]},
		"timing": {"expireAfterMs": 30000},
		"notifyAudio": false,
		"language": "en"
	}`))
	if err != nil {
		t.Fatalf("PatchSettings valid: %v", err)
	}
	if patched.DefaultDmMode != model.ModeGhost ||
		patched.DefaultGroupMode != model.ModeGhost ||
		!patched.QuietHours.Enabled ||
		patched.QuietHours.Start != "23:30" ||
		patched.QuietHours.End != "08:00" ||
		!slices.Equal(patched.QuietHours.Days, []int{1, 2, 3, 4, 5}) ||
		patched.Timing.ExpireAfterMs != 30000 ||
		patched.Timing.SendGraceMs != def.Timing.SendGraceMs ||
		patched.NotifyAudio ||
		patched.Language != "en" {
		t.Fatalf("unexpected patched settings: %+v", patched)
	}

	// Persisted settings match.
	reloaded, err := s.GetSettings(ctx)
	if err != nil {
		t.Fatalf("GetSettings reloaded: %v", err)
	}
	if reloaded.QuietHours.Start != "23:30" || reloaded.Timing.ExpireAfterMs != 30000 || reloaded.Language != "en" {
		t.Fatalf("reloaded settings mismatch: %+v", reloaded)
	}

	// Validation errors must be rejected without mutating saved state.
	invalidPatches := []string{
		``,
		`[]`,
		`{"defaultDmMode": "invalid"}`,
		`{"defaultGroupMode": ""}`,
		`{"quietHours": {"start": "24:00"}}`,
		`{"quietHours": {"end": "8:00"}}`,
		`{"quietHours": {"end": "12:60"}}`,
		`{"quietHours": {"days": [0, 1]}}`,
		`{"quietHours": {"days": [1, 8]}}`,
		`{"quietHours": {"days": [1, 1]}}`,
		`{"quietHours": null}`,
		`{"timing": null}`,
		`{"pausedUntil": -1}`,
		`{"rateLimitPer10Min": 0}`,
		`{"rateLimitPer10Min": 21}`,
		`{"timing": {"expireAfterMs": 5000}}`,
		`{"timing": {"sendGraceMs": 1000}}`,
		`{"timing": {"minGhostTypingMs": 100}}`,
		`{"timing": {"lateMessageWindowMs": 70000}}`,
		`{"retentionDays": -5}`,
		`{"language": "de"}`,
		`{"unknownField": 123}`,
	}
	for _, p := range invalidPatches {
		if _, err := s.PatchSettings(ctx, json.RawMessage(p)); !errors.Is(err, ErrInvalidInput) {
			t.Errorf("PatchSettings(%s) err = %v, want ErrInvalidInput", p, err)
		}
	}

	// Confirm saved state stayed intact after failed patches.
	afterFail, err := s.GetSettings(ctx)
	if err != nil {
		t.Fatalf("GetSettings after invalid patches: %v", err)
	}
	if afterFail.DefaultDmMode != model.ModeGhost || afterFail.QuietHours.Start != "23:30" {
		t.Fatalf("settings corrupted after invalid patch: %+v", afterFail)
	}
}

func sessionIDs(rows []SessionRow) []string {
	out := make([]string, len(rows))
	for i, r := range rows {
		out[i] = r.ID
	}
	return out
}

func TestSetRuleByID(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)

	a, err := s.SetRule(ctx, model.Rule{ContactID: "a@s.whatsapp.net", Mode: model.ModeGhost})
	if err != nil {
		t.Fatal(err)
	}
	b, err := s.SetRule(ctx, model.Rule{ContactID: "b@s.whatsapp.net", Mode: model.ModeGhost})
	if err != nil {
		t.Fatal(err)
	}

	// Edit with same target and id.
	got, err := s.SetRule(ctx, model.Rule{ID: a.ID, ContactID: "a@s.whatsapp.net", Mode: model.ModeAll, VIP: true})
	if err != nil {
		t.Fatalf("edit same target: %v", err)
	}
	if got.ID != a.ID || got.Mode != model.ModeAll || !got.VIP {
		t.Fatalf("edit result = %+v", got)
	}

	// Retarget with id.
	got, err = s.SetRule(ctx, model.Rule{ID: a.ID, ContactID: "c@s.whatsapp.net", Mode: model.ModeGhost})
	if err != nil {
		t.Fatalf("retarget: %v", err)
	}
	if got.ID != a.ID || got.ContactID != "c@s.whatsapp.net" {
		t.Fatalf("retarget result = %+v", got)
	}

	// Collision with another rule's target.
	if _, err := s.SetRule(ctx, model.Rule{ID: a.ID, ContactID: b.ContactID, Mode: model.ModeGhost}); !errors.Is(err, ErrInvalidInput) {
		t.Fatalf("collision err = %v, want ErrInvalidInput", err)
	}

	all, err := s.ListRules(ctx)
	if err != nil || len(all) != 2 {
		t.Fatalf("rules = %v, err %v; want 2", all, err)
	}
}

func TestListSessionsCursorWithTies(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	base := time.Date(2026, 5, 1, 10, 0, 0, 0, time.UTC)
	mk := func(id string, at time.Time) model.Session {
		return model.Session{
			ID: id, ChatID: "c@s.whatsapp.net", SenderID: "c@s.whatsapp.net",
			Media: model.MediaText, State: model.SessionSent,
			StartedAt: at, LastSignalAt: at,
		}
	}
	// 5 sessions share one millisecond, 2 are older.
	for _, id := range []string{"s1", "s2", "s3", "s4", "s5"} {
		if err := s.UpsertSession(ctx, mk(id, base)); err != nil {
			t.Fatal(err)
		}
	}
	for _, id := range []string{"o1", "o2"} {
		if err := s.UpsertSession(ctx, mk(id, base.Add(-time.Second))); err != nil {
			t.Fatal(err)
		}
	}

	var seen []string
	q := ListQuery{Limit: 2}
	for i := 0; i < 10; i++ {
		items, next, err := s.ListSessions(ctx, q)
		if err != nil {
			t.Fatal(err)
		}
		for _, it := range items {
			seen = append(seen, it.ID)
		}
		if next == nil {
			break
		}
		q.Before = *next
		q.BeforeID = items[len(items)-1].ID
	}
	want := []string{"s5", "s4", "s3", "s2", "s1", "o2", "o1"}
	if !slices.Equal(seen, want) {
		t.Fatalf("paged ids = %v, want %v", seen, want)
	}
}

func TestCountsSince(t *testing.T) {
	ctx := context.Background()
	s, _ := openTestStore(t)
	now := time.Date(2026, 5, 10, 12, 0, 0, 0, time.UTC)
	add := func(id, state string, at time.Time) {
		t.Helper()
		err := s.UpsertSession(ctx, model.Session{
			ID: id, ChatID: "c@s.whatsapp.net", SenderID: "c@s.whatsapp.net",
			Media: model.MediaText, State: state, StartedAt: at, LastSignalAt: at,
		})
		if err != nil {
			t.Fatal(err)
		}
	}
	add("a", model.SessionAbandoned, now.Add(-time.Hour))
	add("b", model.SessionSent, now.Add(-2*time.Hour))
	add("c", model.SessionAbandoned, now.Add(-48*time.Hour))
	c, err := s.CountsSince(ctx, now.Add(-3*time.Hour), now)
	if err != nil {
		t.Fatal(err)
	}
	if c.Total != 2 || c.Ghost != 1 || c.Sent != 1 {
		t.Fatalf("counts = %+v", c)
	}
}
