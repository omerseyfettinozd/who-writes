package api

import (
	"context"
	"encoding/json"
	"errors"
	"io"
	"log/slog"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/coder/websocket"

	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
)

type fakeBackend struct {
	mu    sync.Mutex
	calls []string

	statusFn            func(ctx context.Context) (model.Status, error)
	pairStartFn         func(ctx context.Context, method, phone string) error
	pairCancelFn        func(ctx context.Context) error
	accountLogoutFn     func(ctx context.Context) error
	sessionsListFn      func(ctx context.Context, p SessionsListParams) (SessionsListResult, error)
	sessionsDeleteFn    func(ctx context.Context, ids []string, all bool) (int, error)
	statsOverviewFn     func(ctx context.Context, sinceMs *int64) (OverviewDTO, error)
	statsContactFn      func(ctx context.Context, id string) (ContactStatsDTO, error)
	contactsListFn      func(ctx context.Context, p ContactsListParams) ([]model.Contact, error)
	groupParticipantsFn func(ctx context.Context, groupID string) ([]model.Contact, error)
	chatsListFn         func(ctx context.Context, p ChatsListParams) (ChatsListResult, error)
	chatsGetFn          func(ctx context.Context, id string) (ChatSummary, error)
	groupsPulseFn       func(ctx context.Context, groupID string) (GroupPulse, error)
	rulesListFn         func(ctx context.Context) ([]model.Rule, error)
	rulesSetFn          func(ctx context.Context, r model.Rule) (model.Rule, error)
	rulesDeleteFn       func(ctx context.Context, id string) error
	settingsGetFn       func(ctx context.Context) (model.Settings, error)
	settingsSetFn       func(ctx context.Context, patch json.RawMessage) (model.Settings, error)
	notifyTestFn        func(ctx context.Context, kind string) error
	dataExportFn        func(ctx context.Context, format string) (DataExportResult, error)
}

func (f *fakeBackend) record(name string) {
	f.mu.Lock()
	f.calls = append(f.calls, name)
	f.mu.Unlock()
}

func (f *fakeBackend) lastCall() string {
	f.mu.Lock()
	defer f.mu.Unlock()
	if len(f.calls) == 0 {
		return ""
	}
	return f.calls[len(f.calls)-1]
}

func (f *fakeBackend) Status(ctx context.Context) (model.Status, error) {
	f.record("status.get")
	if f.statusFn != nil {
		return f.statusFn(ctx)
	}
	return model.Status{Conn: model.ConnConnected, Online: true, Version: "2.0.0", Platform: "linux"}, nil
}

func (f *fakeBackend) PairStart(ctx context.Context, method, phone string) error {
	f.record("pair.start:" + method + ":" + phone)
	if f.pairStartFn != nil {
		return f.pairStartFn(ctx, method, phone)
	}
	return nil
}

func (f *fakeBackend) PairCancel(ctx context.Context) error {
	f.record("pair.cancel")
	if f.pairCancelFn != nil {
		return f.pairCancelFn(ctx)
	}
	return nil
}

func (f *fakeBackend) AccountLogout(ctx context.Context) error {
	f.record("account.logout")
	if f.accountLogoutFn != nil {
		return f.accountLogoutFn(ctx)
	}
	return nil
}

func (f *fakeBackend) SessionsList(ctx context.Context, p SessionsListParams) (SessionsListResult, error) {
	f.record("sessions.list")
	if f.sessionsListFn != nil {
		return f.sessionsListFn(ctx, p)
	}
	return SessionsListResult{Items: []SessionDTO{{ID: "s1", State: model.SessionAbandoned}}}, nil
}

func (f *fakeBackend) SessionsDelete(ctx context.Context, ids []string, all bool) (int, error) {
	f.record("sessions.delete")
	if f.sessionsDeleteFn != nil {
		return f.sessionsDeleteFn(ctx, ids, all)
	}
	if all {
		return 10, nil
	}
	return len(ids), nil
}

func (f *fakeBackend) StatsOverview(ctx context.Context, sinceMs *int64) (OverviewDTO, error) {
	f.record("stats.overview")
	if f.statsOverviewFn != nil {
		return f.statsOverviewFn(ctx, sinceMs)
	}
	return OverviewDTO{Today: CountsDTO{Total: 3, Ghost: 1, Sent: 2}}, nil
}

func (f *fakeBackend) StatsContact(ctx context.Context, id string) (ContactStatsDTO, error) {
	f.record("stats.contact:" + id)
	if f.statsContactFn != nil {
		return f.statsContactFn(ctx, id)
	}
	return ContactStatsDTO{Total: 5, Ghost: 2}, nil
}

func (f *fakeBackend) ContactsList(ctx context.Context, p ContactsListParams) ([]model.Contact, error) {
	f.record("contacts.list")
	if f.contactsListFn != nil {
		return f.contactsListFn(ctx, p)
	}
	return []model.Contact{{ID: "905551112233@s.whatsapp.net", Name: "Ali"}}, nil
}

func (f *fakeBackend) ChatsList(ctx context.Context, p ChatsListParams) (ChatsListResult, error) {
	f.record("chats.list")
	if f.chatsListFn != nil {
		return f.chatsListFn(ctx, p)
	}
	return ChatsListResult{}, nil
}

func (f *fakeBackend) ChatsGet(ctx context.Context, id string) (ChatSummary, error) {
	f.record("chats.get")
	if f.chatsGetFn != nil {
		return f.chatsGetFn(ctx, id)
	}
	return ChatSummary{ID: id}, nil
}

func (f *fakeBackend) GroupsPulse(ctx context.Context, groupID string) (GroupPulse, error) {
	f.record("groups.pulse")
	if f.groupsPulseFn != nil {
		return f.groupsPulseFn(ctx, groupID)
	}
	return GroupPulse{}, nil
}

func (f *fakeBackend) GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error) {
	f.record("groups.participants:" + groupID)
	if f.groupParticipantsFn != nil {
		return f.groupParticipantsFn(ctx, groupID)
	}
	return []model.Contact{{ID: "905551112233@s.whatsapp.net", Name: "Ali"}}, nil
}

func (f *fakeBackend) RulesList(ctx context.Context) ([]model.Rule, error) {
	f.record("rules.list")
	if f.rulesListFn != nil {
		return f.rulesListFn(ctx)
	}
	return []model.Rule{{ID: "r1", ContactID: "905551112233@s.whatsapp.net", Mode: model.ModeGhost}}, nil
}

func (f *fakeBackend) RulesSet(ctx context.Context, r model.Rule) (model.Rule, error) {
	f.record("rules.set")
	if f.rulesSetFn != nil {
		return f.rulesSetFn(ctx, r)
	}
	if r.ID == "" {
		r.ID = "generated-id"
	}
	return r, nil
}

func (f *fakeBackend) RulesDelete(ctx context.Context, id string) error {
	f.record("rules.delete:" + id)
	if f.rulesDeleteFn != nil {
		return f.rulesDeleteFn(ctx, id)
	}
	return nil
}

func (f *fakeBackend) SettingsGet(ctx context.Context) (model.Settings, error) {
	f.record("settings.get")
	if f.settingsGetFn != nil {
		return f.settingsGetFn(ctx)
	}
	return model.DefaultSettings(), nil
}

func (f *fakeBackend) SettingsSet(ctx context.Context, patch json.RawMessage) (model.Settings, error) {
	f.record("settings.set")
	if f.settingsSetFn != nil {
		return f.settingsSetFn(ctx, patch)
	}
	cfg := model.DefaultSettings()
	_ = json.Unmarshal(patch, &cfg)
	return cfg, nil
}

func (f *fakeBackend) NotifyTest(ctx context.Context, kind string) error {
	f.record("notify.test:" + kind)
	if f.notifyTestFn != nil {
		return f.notifyTestFn(ctx, kind)
	}
	return nil
}

func (f *fakeBackend) DataExport(ctx context.Context, format string) (DataExportResult, error) {
	f.record("data.export:" + format)
	if f.dataExportFn != nil {
		return f.dataExportFn(ctx, format)
	}
	return DataExportResult{Path: "/tmp/who-writes." + format}, nil
}

func testLogger() *slog.Logger {
	return slog.New(slog.NewTextHandler(io.Discard, nil))
}

type decodedResp struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Result  json.RawMessage `json:"result"`
	Error   *RPCError       `json:"error"`
}

func TestRouterTable(t *testing.T) {
	ctx := context.Background()

	tests := []struct {
		name        string
		req         string
		setup       func(*fakeBackend)
		wantNil     bool
		wantErrCode int
		wantCall    string
		checkResult func(t *testing.T, raw json.RawMessage)
	}{
		{
			name: "auth ok",
			req:  `{"jsonrpc":"2.0","id":0,"method":"auth","params":{"token":"abc"}}`,
			checkResult: func(t *testing.T, raw json.RawMessage) {
				var r OKResult
				if err := json.Unmarshal(raw, &r); err != nil || !r.OK {
					t.Fatalf("unexpected result: %s", raw)
				}
			},
		},
		{
			name:        "auth missing token",
			req:         `{"jsonrpc":"2.0","id":1,"method":"auth","params":{}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "status.get",
			req:      `{"jsonrpc":"2.0","id":1,"method":"status.get"}`,
			wantCall: "status.get",
			checkResult: func(t *testing.T, raw json.RawMessage) {
				var st model.Status
				if err := json.Unmarshal(raw, &st); err != nil || st.Conn != model.ConnConnected {
					t.Fatalf("unexpected status: %s", raw)
				}
			},
		},
		{
			name:     "pair.start qr",
			req:      `{"jsonrpc":"2.0","id":2,"method":"pair.start","params":{"method":"qr"}}`,
			wantCall: "pair.start:qr:",
		},
		{
			name:     "pair.start code",
			req:      `{"jsonrpc":"2.0","id":3,"method":"pair.start","params":{"method":"code","phone":"905551234567"}}`,
			wantCall: "pair.start:code:905551234567",
		},
		{
			name:        "pair.start code missing phone",
			req:         `{"jsonrpc":"2.0","id":4,"method":"pair.start","params":{"method":"code"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:        "pair.start invalid method",
			req:         `{"jsonrpc":"2.0","id":5,"method":"pair.start","params":{"method":"sms"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name: "pair.start already paired error",
			req:  `{"jsonrpc":"2.0","id":6,"method":"pair.start","params":{"method":"qr"}}`,
			setup: func(b *fakeBackend) {
				b.pairStartFn = func(context.Context, string, string) error {
					return NewError(CodeAlreadyPaired, "already paired")
				}
			},
			wantErrCode: CodeAlreadyPaired,
		},
		{
			name:     "pair.cancel",
			req:      `{"jsonrpc":"2.0","id":7,"method":"pair.cancel"}`,
			wantCall: "pair.cancel",
		},
		{
			name:     "account.logout",
			req:      `{"jsonrpc":"2.0","id":8,"method":"account.logout"}`,
			wantCall: "account.logout",
		},
		{
			name: "account.logout unpaired",
			req:  `{"jsonrpc":"2.0","id":9,"method":"account.logout"}`,
			setup: func(b *fakeBackend) {
				b.accountLogoutFn = func(context.Context) error {
					return NewError(CodeUnpaired, "not paired")
				}
			},
			wantErrCode: CodeUnpaired,
		},
		{
			name:     "sessions.list default",
			req:      `{"jsonrpc":"2.0","id":10,"method":"sessions.list"}`,
			wantCall: "sessions.list",
			checkResult: func(t *testing.T, raw json.RawMessage) {
				if !strings.Contains(string(raw), `"nextBefore":null`) {
					t.Fatalf("expected explicit nextBefore null in %s", raw)
				}
			},
		},
		{
			name:     "sessions.list filtered",
			req:      `{"jsonrpc":"2.0","id":11,"method":"sessions.list","params":{"filter":"ghost","limit":20,"before":1700000000000}}`,
			wantCall: "sessions.list",
		},
		{
			name:        "sessions.list invalid filter",
			req:         `{"jsonrpc":"2.0","id":12,"method":"sessions.list","params":{"filter":"bogus"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:        "sessions.list negative limit",
			req:         `{"jsonrpc":"2.0","id":13,"method":"sessions.list","params":{"limit":-1}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "sessions.delete ids",
			req:      `{"jsonrpc":"2.0","id":14,"method":"sessions.delete","params":{"ids":["a","b"]}}`,
			wantCall: "sessions.delete",
			checkResult: func(t *testing.T, raw json.RawMessage) {
				var r SessionsDeleteResult
				if err := json.Unmarshal(raw, &r); err != nil || r.Deleted != 2 {
					t.Fatalf("expected deleted=2, got %s", raw)
				}
			},
		},
		{
			name:        "sessions.delete empty",
			req:         `{"jsonrpc":"2.0","id":15,"method":"sessions.delete","params":{}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "stats.overview",
			req:      `{"jsonrpc":"2.0","id":16,"method":"stats.overview","params":{"sinceMs":1700000000000}}`,
			wantCall: "stats.overview",
		},
		{
			name:        "stats.overview negative sinceMs",
			req:         `{"jsonrpc":"2.0","id":17,"method":"stats.overview","params":{"sinceMs":-5}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "stats.contact",
			req:      `{"jsonrpc":"2.0","id":18,"method":"stats.contact","params":{"id":"90555@s.whatsapp.net"}}`,
			wantCall: "stats.contact:90555@s.whatsapp.net",
		},
		{
			name:        "stats.contact missing id",
			req:         `{"jsonrpc":"2.0","id":19,"method":"stats.contact","params":{}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "contacts.list",
			req:      `{"jsonrpc":"2.0","id":20,"method":"contacts.list","params":{"kind":"group","limit":10,"offset":0}}`,
			wantCall: "contacts.list",
		},
		{
			name:        "contacts.list invalid kind",
			req:         `{"jsonrpc":"2.0","id":21,"method":"contacts.list","params":{"kind":"bots"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "groups.participants",
			req:      `{"jsonrpc":"2.0","id":22,"method":"groups.participants","params":{"groupId":"123@g.us"}}`,
			wantCall: "groups.participants:123@g.us",
		},
		{
			name:        "groups.participants missing groupId",
			req:         `{"jsonrpc":"2.0","id":23,"method":"groups.participants","params":{}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "rules.list",
			req:      `{"jsonrpc":"2.0","id":24,"method":"rules.list"}`,
			wantCall: "rules.list",
		},
		{
			name:     "rules.set",
			req:      `{"jsonrpc":"2.0","id":25,"method":"rules.set","params":{"groupId":"","contactId":"90555@s.whatsapp.net","mode":"ghost","vip":true}}`,
			wantCall: "rules.set",
		},
		{
			name:        "rules.set invalid mode",
			req:         `{"jsonrpc":"2.0","id":26,"method":"rules.set","params":{"contactId":"90555@s.whatsapp.net","mode":"mute"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:        "rules.set missing target",
			req:         `{"jsonrpc":"2.0","id":27,"method":"rules.set","params":{"mode":"off"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "rules.delete",
			req:      `{"jsonrpc":"2.0","id":28,"method":"rules.delete","params":{"id":"r1"}}`,
			wantCall: "rules.delete:r1",
		},
		{
			name:        "rules.delete missing id",
			req:         `{"jsonrpc":"2.0","id":29,"method":"rules.delete","params":{}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "settings.get",
			req:      `{"jsonrpc":"2.0","id":30,"method":"settings.get"}`,
			wantCall: "settings.get",
		},
		{
			name:     "settings.set",
			req:      `{"jsonrpc":"2.0","id":31,"method":"settings.set","params":{"language":"en"}}`,
			wantCall: "settings.set",
		},
		{
			name:        "settings.set non-object",
			req:         `{"jsonrpc":"2.0","id":32,"method":"settings.set","params":["en"]}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name: "settings.set store validation error maps to -32602",
			req:  `{"jsonrpc":"2.0","id":33,"method":"settings.set","params":{"language":"fr"}}`,
			setup: func(b *fakeBackend) {
				b.settingsSetFn = func(context.Context, json.RawMessage) (model.Settings, error) {
					return model.Settings{}, store.ErrInvalidInput
				}
			},
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "notify.test typing",
			req:      `{"jsonrpc":"2.0","id":34,"method":"notify.test","params":{"kind":"typing"}}`,
			wantCall: "notify.test:typing",
		},
		{
			name:     "notify.test ghost",
			req:      `{"jsonrpc":"2.0","id":35,"method":"notify.test","params":{"kind":"ghost"}}`,
			wantCall: "notify.test:ghost",
		},
		{
			name:        "notify.test invalid kind",
			req:         `{"jsonrpc":"2.0","id":36,"method":"notify.test","params":{"kind":"health"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:     "data.export json",
			req:      `{"jsonrpc":"2.0","id":37,"method":"data.export","params":{"format":"json"}}`,
			wantCall: "data.export:json",
		},
		{
			name:     "data.export csv",
			req:      `{"jsonrpc":"2.0","id":38,"method":"data.export","params":{"format":"csv"}}`,
			wantCall: "data.export:csv",
		},
		{
			name:        "data.export invalid format",
			req:         `{"jsonrpc":"2.0","id":39,"method":"data.export","params":{"format":"xml"}}`,
			wantErrCode: CodeInvalidParams,
		},
		{
			name:        "unknown method",
			req:         `{"jsonrpc":"2.0","id":40,"method":"does.not.exist"}`,
			wantErrCode: CodeMethodNotFound,
		},
		{
			name:        "parse error",
			req:         `{not json`,
			wantErrCode: CodeParseError,
		},
		{
			name:        "invalid request version",
			req:         `{"jsonrpc":"1.0","id":41,"method":"status.get"}`,
			wantErrCode: CodeInvalidRequest,
		},
		{
			name:     "notification returns nil but invokes backend",
			req:      `{"jsonrpc":"2.0","method":"pair.cancel"}`,
			wantNil:  true,
			wantCall: "pair.cancel",
		},
		{
			name: "backend whatsapp error",
			req:  `{"jsonrpc":"2.0","id":42,"method":"groups.participants","params":{"groupId":"1@g.us"}}`,
			setup: func(b *fakeBackend) {
				b.groupParticipantsFn = func(context.Context, string) ([]model.Contact, error) {
					return nil, NewError(CodeWhatsApp, "wa timeout")
				}
			},
			wantErrCode: CodeWhatsApp,
		},
		{
			name: "backend generic internal error",
			req:  `{"jsonrpc":"2.0","id":43,"method":"status.get"}`,
			setup: func(b *fakeBackend) {
				b.statusFn = func(context.Context) (model.Status, error) {
					return model.Status{}, errors.New("boom")
				}
			},
			wantErrCode: CodeInternalError,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			b := &fakeBackend{}
			if tc.setup != nil {
				tc.setup(b)
			}
			r := NewRouter(b, testLogger())
			out := r.Handle(ctx, []byte(tc.req))

			if tc.wantNil {
				if out != nil {
					t.Fatalf("expected nil response for notification, got %s", out)
				}
				if tc.wantCall != "" && b.lastCall() != tc.wantCall {
					t.Fatalf("expected backend call %q, got %q", tc.wantCall, b.lastCall())
				}
				return
			}

			if out == nil {
				t.Fatalf("expected non-nil response")
			}
			var resp decodedResp
			if err := json.Unmarshal(out, &resp); err != nil {
				t.Fatalf("unmarshal response %s: %v", out, err)
			}
			if resp.JSONRPC != "2.0" {
				t.Fatalf("jsonrpc = %q, want 2.0", resp.JSONRPC)
			}

			if tc.wantErrCode != 0 {
				if resp.Error == nil {
					t.Fatalf("expected error %d, got result %s", tc.wantErrCode, resp.Result)
				}
				if resp.Error.Code != tc.wantErrCode {
					t.Fatalf("error code = %d (%s), want %d", resp.Error.Code, resp.Error.Message, tc.wantErrCode)
				}
				return
			}

			if resp.Error != nil {
				t.Fatalf("unexpected rpc error: %+v", resp.Error)
			}
			if tc.wantCall != "" && b.lastCall() != tc.wantCall {
				t.Fatalf("expected backend call %q, got %q", tc.wantCall, b.lastCall())
			}
			if tc.checkResult != nil {
				tc.checkResult(t, resp.Result)
			}
		})
	}
}

func TestDTOConversions(t *testing.T) {
	t0 := time.Date(2026, 11, 28, 10, 0, 0, 0, time.UTC)
	t1 := t0.Add(5 * time.Second)
	t2 := t0.Add(11 * time.Second)

	row := store.SessionRow{
		Session: model.Session{
			ID:           "01TEST",
			ChatID:       "123@g.us",
			SenderID:     "90555@s.whatsapp.net",
			IsGroup:      true,
			Media:        model.MediaAudio,
			StartedAt:    t0,
			LastSignalAt: t1,
			PausedAt:     &t1,
			EndedAt:      &t2,
			Signals:      3,
			TypedMs:      5000,
			State:        model.SessionAbandoned,
			Reason:       model.ReasonPaused,
			Notified:     true,
		},
		ChatName:       "Aile",
		SenderName:     "Ahmet",
		ChatTitle:      "Aile",
		SenderTitle:    "Ahmet",
		SenderSubtitle: "+90 555 000 00 00",
	}
	dto := ToSessionDTO(row)
	if dto.StartedAt != t0.UnixMilli() || dto.LastSignalAt != t1.UnixMilli() {
		t.Fatalf("unexpected timestamps: %+v", dto)
	}
	if dto.PausedAt == nil || *dto.PausedAt != t1.UnixMilli() {
		t.Fatalf("unexpected pausedAt: %v", dto.PausedAt)
	}
	if dto.EndedAt == nil || *dto.EndedAt != t2.UnixMilli() {
		t.Fatalf("unexpected endedAt: %v", dto.EndedAt)
	}
	if dto.ChatName != "Aile" || dto.SenderName != "Ahmet" || dto.ChatTitle != "Aile" ||
		dto.SenderTitle != "Ahmet" || dto.SenderSubtitle != "+90 555 000 00 00" {
		t.Fatalf("unexpected names: %+v", dto)
	}
	raw, err := json.Marshal(dto)
	if err != nil {
		t.Fatal(err)
	}
	for _, key := range []string{`"senderTitle":"Ahmet"`, `"senderSubtitle":"+90 555 000 00 00"`, `"chatTitle":"Aile"`, `"senderName":"Ahmet"`, `"chatName":"Aile"`} {
		if !strings.Contains(string(raw), key) {
			t.Fatalf("session JSON missing %s: %s", key, raw)
		}
	}

	cs := ToContactStatsDTO(store.ContactStats{
		Total:            2,
		Ghost:            1,
		LastSeenTypingAt: &t2,
	})
	if cs.LastSeenTypingAt == nil || *cs.LastSeenTypingAt != t2.UnixMilli() {
		t.Fatalf("unexpected lastSeenTypingAt: %v", cs.LastSeenTypingAt)
	}

	ov := ToOverviewDTO(store.Overview{
		Today: store.Counts{Total: 1},
	})
	if ov.TopGhosters == nil || len(ov.TopGhosters) != 0 {
		t.Fatalf("expected non-nil empty slice for TopGhosters, got %#v", ov.TopGhosters)
	}
}

func TestServerHTTPAndWebSocket(t *testing.T) {
	b := &fakeBackend{}
	router := NewRouter(b, testLogger())

	evCh := make(chan Event, 8)
	srv := NewServer(router, func() (<-chan Event, func()) {
		return evCh, func() {}
	}, "", testLogger())

	ts := httptest.NewServer(srv.Handler())
	defer ts.Close()

	// 1. Non-/rpc path returns 404.
	resp, err := http.Get(ts.URL + "/other")
	if err != nil {
		t.Fatalf("GET /other: %v", err)
	}
	resp.Body.Close()
	if resp.StatusCode != http.StatusNotFound {
		t.Fatalf("GET /other status = %d, want 404", resp.StatusCode)
	}

	// 2. Origin header is rejected with 403.
	wsURL := "ws" + strings.TrimPrefix(ts.URL, "http") + "/rpc"
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()

	_, httpResp, err := websocket.Dial(ctx, wsURL, &websocket.DialOptions{
		HTTPHeader: http.Header{"Origin": []string{"http://evil.example"}},
	})
	if err == nil {
		t.Fatalf("expected dial with Origin header to fail")
	}
	if httpResp == nil || httpResp.StatusCode != http.StatusForbidden {
		t.Fatalf("expected 403 for Origin header, got %v", httpResp)
	}

	// 3. Wrong token closes with 4401.
	t.Run("wrong token 4401", func(t *testing.T) {
		c, _, err := websocket.Dial(ctx, wsURL, nil)
		if err != nil {
			t.Fatalf("dial: %v", err)
		}
		defer c.CloseNow()

		if err := c.Write(ctx, websocket.MessageText, []byte(`{"jsonrpc":"2.0","id":0,"method":"auth","params":{"token":"wrong"}}`)); err != nil {
			t.Fatalf("write auth: %v", err)
		}
		_, _, err = c.Read(ctx)
		if code := websocket.CloseStatus(err); code != StatusUnauthorized {
			t.Fatalf("close status = %d, want %d (err=%v)", code, StatusUnauthorized, err)
		}
	})

	// 4. First message not auth closes with 4401.
	t.Run("non-auth first message 4401", func(t *testing.T) {
		c, _, err := websocket.Dial(ctx, wsURL, nil)
		if err != nil {
			t.Fatalf("dial: %v", err)
		}
		defer c.CloseNow()

		if err := c.Write(ctx, websocket.MessageText, []byte(`{"jsonrpc":"2.0","id":1,"method":"status.get"}`)); err != nil {
			t.Fatalf("write: %v", err)
		}
		_, _, err = c.Read(ctx)
		if code := websocket.CloseStatus(err); code != StatusUnauthorized {
			t.Fatalf("close status = %d, want %d (err=%v)", code, StatusUnauthorized, err)
		}
	})

	// 5. Valid auth -> RPC request/response + event delivery.
	t.Run("auth ok rpc and events", func(t *testing.T) {
		c, _, err := websocket.Dial(ctx, wsURL, nil)
		if err != nil {
			t.Fatalf("dial: %v", err)
		}
		defer c.CloseNow()

		authMsg := `{"jsonrpc":"2.0","id":0,"method":"auth","params":{"token":"` + srv.Token() + `"}}`
		if err := c.Write(ctx, websocket.MessageText, []byte(authMsg)); err != nil {
			t.Fatalf("write auth: %v", err)
		}
		_, authRaw, err := c.Read(ctx)
		if err != nil {
			t.Fatalf("read auth resp: %v", err)
		}
		var authResp decodedResp
		if err := json.Unmarshal(authRaw, &authResp); err != nil || authResp.Error != nil {
			t.Fatalf("unexpected auth resp: %s", authRaw)
		}

		// RPC request/response.
		if err := c.Write(ctx, websocket.MessageText, []byte(`{"jsonrpc":"2.0","id":10,"method":"status.get"}`)); err != nil {
			t.Fatalf("write status.get: %v", err)
		}
		_, stRaw, err := c.Read(ctx)
		if err != nil {
			t.Fatalf("read status resp: %v", err)
		}
		var stResp decodedResp
		if err := json.Unmarshal(stRaw, &stResp); err != nil || stResp.Error != nil {
			t.Fatalf("unexpected status resp: %s", stRaw)
		}
		var st model.Status
		if err := json.Unmarshal(stResp.Result, &st); err != nil || st.Conn != model.ConnConnected {
			t.Fatalf("unexpected status payload: %s", stResp.Result)
		}

		// Server -> client event push.
		evCh <- Event{Method: EventPairQR, Params: PairQRParams{Code: "QR-123"}}
		_, evRaw, err := c.Read(ctx)
		if err != nil {
			t.Fatalf("read event: %v", err)
		}
		var ev struct {
			JSONRPC string       `json:"jsonrpc"`
			ID      any          `json:"id"`
			Method  string       `json:"method"`
			Params  PairQRParams `json:"params"`
		}
		if err := json.Unmarshal(evRaw, &ev); err != nil {
			t.Fatalf("unmarshal event %s: %v", evRaw, err)
		}
		if ev.JSONRPC != "2.0" || ev.ID != nil || ev.Method != EventPairQR || ev.Params.Code != "QR-123" {
			t.Fatalf("unexpected event envelope: %s", evRaw)
		}
	})
}

func TestServerListenAndServeAPIJSON(t *testing.T) {
	dir := t.TempDir()
	router := NewRouter(&fakeBackend{}, testLogger())
	srv := NewServer(router, nil, dir, testLogger())

	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- srv.ListenAndServe(ctx)
	}()

	apiPath := filepath.Join(dir, "api.json")
	deadline := time.Now().Add(3 * time.Second)
	var data []byte
	for {
		var err error
		data, err = os.ReadFile(apiPath)
		if err == nil && len(data) > 0 {
			break
		}
		if time.Now().After(deadline) {
			cancel()
			t.Fatalf("timed out waiting for %s", apiPath)
		}
		runtimeYield()
	}

	info, err := os.Stat(apiPath)
	if err != nil {
		cancel()
		t.Fatalf("stat api.json: %v", err)
	}
	if perm := info.Mode().Perm(); perm != 0o600 {
		cancel()
		t.Fatalf("api.json perm = %o, want 0600", perm)
	}

	var disc DiscoveryFile
	if err := json.Unmarshal(data, &disc); err != nil {
		cancel()
		t.Fatalf("unmarshal api.json: %v", err)
	}
	if disc.Port <= 0 || disc.Port != srv.Port() {
		cancel()
		t.Fatalf("unexpected port in api.json: %+v (srv.Port=%d)", disc, srv.Port())
	}
	if len(disc.Token) != 64 || disc.Token != srv.Token() {
		cancel()
		t.Fatalf("unexpected token length %d in api.json", len(disc.Token))
	}

	cancel()
	if err := <-done; err != nil {
		t.Fatalf("ListenAndServe returned error: %v", err)
	}
	if _, err := os.Stat(apiPath); !errors.Is(err, os.ErrNotExist) {
		t.Fatalf("expected api.json to be removed on shutdown, stat err=%v", err)
	}
}

func runtimeYield() {
	// Yield without time.Sleep.
	done := make(chan struct{})
	close(done)
	<-done
}

func TestServerPairCancelWhilePairStartInFlight(t *testing.T) {
	started := make(chan struct{})
	release := make(chan struct{})
	b := &fakeBackend{
		pairStartFn: func(ctx context.Context, method, phone string) error {
			close(started)
			select {
			case <-release:
			case <-ctx.Done():
			}
			return nil
		},
	}
	srv := NewServer(NewRouter(b, testLogger()), nil, "", testLogger())
	ts := httptest.NewServer(srv.Handler())
	defer ts.Close()

	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	c, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(ts.URL, "http")+"/rpc", nil)
	if err != nil {
		t.Fatalf("dial: %v", err)
	}
	defer c.CloseNow()

	send := func(msg string) {
		t.Helper()
		if err := c.Write(ctx, websocket.MessageText, []byte(msg)); err != nil {
			t.Fatalf("write: %v", err)
		}
	}
	read := func() decodedResp {
		t.Helper()
		_, raw, err := c.Read(ctx)
		if err != nil {
			t.Fatalf("read: %v", err)
		}
		var r decodedResp
		if err := json.Unmarshal(raw, &r); err != nil {
			t.Fatalf("unmarshal %s: %v", raw, err)
		}
		return r
	}

	send(`{"jsonrpc":"2.0","id":0,"method":"auth","params":{"token":"` + srv.Token() + `"}}`)
	read()

	send(`{"jsonrpc":"2.0","id":1,"method":"pair.start","params":{"method":"qr"}}`)
	<-started
	send(`{"jsonrpc":"2.0","id":2,"method":"pair.cancel"}`)

	r := read()
	if string(r.ID) != "2" || r.Error != nil {
		t.Fatalf("expected pair.cancel (id 2) answered first, got id=%s err=%v", r.ID, r.Error)
	}
	close(release)
	r = read()
	if string(r.ID) != "1" || r.Error != nil {
		t.Fatalf("expected pair.start (id 1) response, got id=%s err=%v", r.ID, r.Error)
	}
}
