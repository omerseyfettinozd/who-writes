package service

import (
	"context"
	"encoding/csv"
	"encoding/json"
	"fmt"
	"os"
	"slices"
	"strings"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
)

func TestDataExportOmitsUnusedContactsAndGroupMembers(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	const (
		aliID   = "905321000001@s.whatsapp.net"
		veliID  = "905321000002@s.whatsapp.net"
		groupID = "120363000999@g.us"
	)

	h := newHarness(t, base, "android", func(st *store.Store) {
		ctx := context.Background()
		contacts := make([]model.Contact, 0, 1002)
		contacts = append(contacts,
			model.Contact{ID: groupID, Name: "Büyük Grup", IsGroup: true, MemberCount: 1000},
			model.Contact{ID: aliID, Name: "Ali Veli"},
			model.Contact{ID: veliID, PushName: "Veli"},
		)
		// 1000 extra members / address-book contacts with no typing sessions.
		for i := range 1000 {
			contacts = append(contacts, model.Contact{
				ID:       fmt.Sprintf("90540000%04d@s.whatsapp.net", i),
				Name:     fmt.Sprintf("Üye %04d", i),
				PushName: fmt.Sprintf("Push %04d", i),
				Phone:    fmt.Sprintf("90540000%04d", i),
			})
		}
		if err := st.UpsertContacts(ctx, contacts); err != nil {
			t.Fatalf("UpsertContacts: %v", err)
		}

		addSess := func(id, chatID, senderID string, isGroup bool, offset time.Duration) {
			at := base.Add(offset)
			end := at.Add(3 * time.Second)
			if err := st.UpsertSession(ctx, model.Session{
				ID:           id,
				ChatID:       chatID,
				SenderID:     senderID,
				IsGroup:      isGroup,
				StartedAt:    at,
				LastSignalAt: end,
				EndedAt:      &end,
				Signals:      2,
				TypedMs:      3000,
				State:        model.SessionAbandoned,
			}); err != nil {
				t.Fatalf("UpsertSession %s: %v", id, err)
			}
		}
		addSess("s1", aliID, aliID, false, 1*time.Minute)
		addSess("s2", groupID, veliID, true, 2*time.Minute)

		if _, err := st.SetRule(ctx, model.Rule{ContactID: aliID, Mode: model.ModeGhost, VIP: true}); err != nil {
			t.Fatalf("SetRule: %v", err)
		}
	})
	h.wa.mu.Lock()
	h.wa.participants[groupID] = []model.Contact{
		{ID: veliID, PushName: "Veli"},
		{ID: "905400000000@s.whatsapp.net", Name: "Üye 0000"},
	}
	h.wa.mu.Unlock()

	ctx := context.Background()
	jsonRes, err := h.svc.DataExport(ctx, "json")
	if err != nil {
		t.Fatalf("DataExport json: %v", err)
	}
	csvRes, err := h.svc.DataExport(ctx, "csv")
	if err != nil {
		t.Fatalf("DataExport csv: %v", err)
	}

	if len(jsonRes.Content) > 16*1024 {
		t.Fatalf("json export unexpectedly large (%d bytes); unused contacts leaked", len(jsonRes.Content))
	}

	var payload exportPayload
	if err := json.Unmarshal([]byte(jsonRes.Content), &payload); err != nil {
		t.Fatalf("unmarshal json export: %v", err)
	}
	if len(payload.Sessions) != 2 {
		t.Fatalf("sessions len = %d, want 2", len(payload.Sessions))
	}
	if len(payload.Rules) != 1 || payload.Rules[0].ContactID != aliID {
		t.Fatalf("rules = %+v, want 1 rule for %s", payload.Rules, aliID)
	}
	if payload.Settings.DefaultDmMode == "" {
		t.Fatalf("settings missing: %+v", payload.Settings)
	}

	wantContacts := []exportContactSummary{
		{ID: groupID, Title: "Büyük Grup", IsGroup: true},
		{ID: aliID, Title: "Ali Veli", IsGroup: false},
		{ID: veliID, Title: "~ Veli", IsGroup: false},
	}
	if !slices.Equal(payload.Contacts, wantContacts) {
		t.Fatalf("contacts = %+v, want %+v", payload.Contacts, wantContacts)
	}

	// Verify serialized contact objects contain only id, title, isGroup.
	var rawDoc struct {
		Contacts []map[string]any `json:"contacts"`
	}
	if err := json.Unmarshal([]byte(jsonRes.Content), &rawDoc); err != nil {
		t.Fatalf("unmarshal raw contacts: %v", err)
	}
	for _, c := range rawDoc.Contacts {
		if len(c) != 3 {
			t.Fatalf("contact summary must only have id/title/isGroup, got %+v", c)
		}
		for _, k := range []string{"id", "title", "isGroup"} {
			if _, ok := c[k]; !ok {
				t.Fatalf("contact summary missing %q: %+v", k, c)
			}
		}
	}

	// Verify CSV and JSON contain the exact same session set.
	assertCSVMatchesJSONSessions(t, csvRes.Content, payload.Sessions)
}

func TestDataExportExcludesSelfAccountAndMatchesCSVAcrossPages(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	const (
		selfPhone = "905320000000"
		selfJID   = selfPhone + "@s.whatsapp.net"
		selfLID   = "999888777@lid"
		otherID   = "905321112233@s.whatsapp.net"
		groupID   = "120363000555@g.us"
	)

	h := newHarness(t, base, "linux", func(st *store.Store) {
		ctx := context.Background()
		if err := st.UpsertContacts(ctx, []model.Contact{
			{ID: selfJID, LID: selfLID, Name: "Ben", Phone: selfPhone},
			{ID: otherID, Name: "Deniz"},
			{ID: groupID, Name: "Sohbet Grubu", IsGroup: true, MemberCount: 5},
		}); err != nil {
			t.Fatalf("UpsertContacts: %v", err)
		}
		if err := st.PutLIDMapping(ctx, selfLID, selfJID); err != nil {
			t.Fatalf("PutLIDMapping: %v", err)
		}

		// Self sessions (DM by PN, group typing by LID, DM by device JID) must never export.
		for i, s := range []model.Session{
			{ID: "self-dm", ChatID: selfJID, SenderID: selfJID, StartedAt: base, LastSignalAt: base, Signals: 1, State: model.SessionSent},
			{ID: "self-lid", ChatID: groupID, SenderID: selfLID, IsGroup: true, StartedAt: base.Add(time.Second), LastSignalAt: base.Add(time.Second), Signals: 1, State: model.SessionAbandoned},
			{ID: "self-dev", ChatID: selfPhone + ":2@s.whatsapp.net", SenderID: selfPhone + ":2@s.whatsapp.net", StartedAt: base.Add(2 * time.Second), LastSignalAt: base.Add(2 * time.Second), Signals: 1, State: model.SessionSent},
		} {
			if err := st.UpsertSession(ctx, s); err != nil {
				t.Fatalf("UpsertSession self[%d]: %v", i, err)
			}
		}

		// More than 200 non-self sessions to exercise multi-page loadAllSessions.
		for i := range 215 {
			at := base.Add(time.Duration(i+10) * time.Second)
			end := at.Add(2 * time.Second)
			chat := otherID
			isGrp := false
			if i%3 == 0 {
				chat = groupID
				isGrp = true
			}
			if err := st.UpsertSession(ctx, model.Session{
				ID:           fmt.Sprintf("sess-%03d", i),
				ChatID:       chat,
				SenderID:     otherID,
				IsGroup:      isGrp,
				StartedAt:    at,
				LastSignalAt: end,
				EndedAt:      &end,
				Signals:      2,
				TypedMs:      2000,
				State:        model.SessionAbandoned,
			}); err != nil {
				t.Fatalf("UpsertSession %d: %v", i, err)
			}
		}

		if _, err := st.SetRule(ctx, model.Rule{ContactID: selfJID, Mode: model.ModeOff}); err != nil {
			t.Fatalf("SetRule self: %v", err)
		}
		if _, err := st.SetRule(ctx, model.Rule{ContactID: otherID, Mode: model.ModeAll, VIP: true}); err != nil {
			t.Fatalf("SetRule other: %v", err)
		}
	})
	h.wa.mu.Lock()
	h.wa.status.Me = &model.Me{JID: selfJID, Name: "Ben", Phone: selfPhone}
	h.wa.mu.Unlock()

	ctx := context.Background()
	jsonRes, err := h.svc.DataExport(ctx, "json")
	if err != nil {
		t.Fatalf("DataExport json: %v", err)
	}
	csvRes, err := h.svc.DataExport(ctx, "csv")
	if err != nil {
		t.Fatalf("DataExport csv: %v", err)
	}

	rawJSON, err := os.ReadFile(jsonRes.Path)
	if err != nil {
		t.Fatalf("read json file: %v", err)
	}
	rawCSV, err := os.ReadFile(csvRes.Path)
	if err != nil {
		t.Fatalf("read csv file: %v", err)
	}

	for _, forbidden := range []string{selfPhone, selfJID, selfLID} {
		if strings.Contains(string(rawJSON), forbidden) {
			t.Fatalf("json export must not contain own account %q", forbidden)
		}
		if strings.Contains(string(rawCSV), forbidden) {
			t.Fatalf("csv export must not contain own account %q", forbidden)
		}
	}

	var payload exportPayload
	if err := json.Unmarshal(rawJSON, &payload); err != nil {
		t.Fatalf("unmarshal json: %v", err)
	}
	if len(payload.Sessions) != 215 {
		t.Fatalf("json sessions len = %d, want 215", len(payload.Sessions))
	}
	if len(payload.Rules) != 1 || payload.Rules[0].ContactID != otherID {
		t.Fatalf("rules = %+v, want only %s", payload.Rules, otherID)
	}
	wantContacts := []exportContactSummary{
		{ID: groupID, Title: "Sohbet Grubu", IsGroup: true},
		{ID: otherID, Title: "Deniz", IsGroup: false},
	}
	if !slices.Equal(payload.Contacts, wantContacts) {
		t.Fatalf("contacts = %+v, want %+v", payload.Contacts, wantContacts)
	}

	assertCSVMatchesJSONSessions(t, string(rawCSV), payload.Sessions)
}

func TestDataExportEmptySessions(t *testing.T) {
	base := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	h := newHarness(t, base, "android", func(st *store.Store) {
		_ = st.UpsertContacts(context.Background(), []model.Contact{
			{ID: "905321000001@s.whatsapp.net", Name: "Unused"},
		})
	})

	ctx := context.Background()
	jsonRes, err := h.svc.DataExport(ctx, "json")
	if err != nil {
		t.Fatalf("DataExport json: %v", err)
	}
	csvRes, err := h.svc.DataExport(ctx, "csv")
	if err != nil {
		t.Fatalf("DataExport csv: %v", err)
	}

	var payload exportPayload
	if err := json.Unmarshal([]byte(jsonRes.Content), &payload); err != nil {
		t.Fatalf("unmarshal json: %v", err)
	}
	if payload.Sessions == nil || len(payload.Sessions) != 0 {
		t.Fatalf("expected non-nil empty sessions, got %#v", payload.Sessions)
	}
	if payload.Contacts == nil || len(payload.Contacts) != 0 {
		t.Fatalf("expected non-nil empty contacts, got %#v", payload.Contacts)
	}
	assertCSVMatchesJSONSessions(t, csvRes.Content, payload.Sessions)
}

func assertCSVMatchesJSONSessions(t *testing.T, rawCSV string, jsonSessions []api.SessionDTO) {
	t.Helper()
	records, err := csv.NewReader(strings.NewReader(rawCSV)).ReadAll()
	if err != nil {
		t.Fatalf("parse csv: %v", err)
	}
	if len(records) == 0 {
		t.Fatal("csv missing header")
	}
	rows := records[1:]
	if len(rows) != len(jsonSessions) {
		t.Fatalf("csv session count = %d, json session count = %d", len(rows), len(jsonSessions))
	}
	csvIDs := make([]string, len(rows))
	jsonIDs := make([]string, len(jsonSessions))
	for i := range rows {
		csvIDs[i] = rows[i][0]
		jsonIDs[i] = jsonSessions[i].ID
	}
	slices.Sort(csvIDs)
	slices.Sort(jsonIDs)
	if !slices.Equal(csvIDs, jsonIDs) {
		t.Fatalf("csv session IDs %v != json session IDs %v", csvIDs, jsonIDs)
	}
}
