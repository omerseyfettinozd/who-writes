package api

import (
	"context"
	"encoding/json"
	"strings"
	"testing"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func rpc(t *testing.T, r *Router, req string) (result json.RawMessage, errCode int) {
	t.Helper()
	out := r.Handle(context.Background(), []byte(req))
	var resp struct {
		Result json.RawMessage `json:"result"`
		Error  *RPCError       `json:"error"`
	}
	if err := json.Unmarshal(out, &resp); err != nil {
		t.Fatalf("bad response %s: %v", out, err)
	}
	if resp.Error != nil {
		return nil, resp.Error.Code
	}
	return resp.Result, 0
}

func TestChatsListRouter(t *testing.T) {
	tests := []struct {
		name        string
		params      string
		wantErrCode int
		check       func(t *testing.T, p ChatsListParams)
	}{
		{"defaults", `{"kind":"contact"}`, 0, func(t *testing.T, p ChatsListParams) {
			if p.Kind != "contact" || !p.ActiveOnlyValue() || p.Limit != 0 || p.Offset != 0 || p.Query != "" {
				t.Fatalf("params = %+v", p)
			}
		}},
		{"all fields", `{"kind":"group","activeOnly":false,"query":"aile","limit":500,"offset":20}`, 0, func(t *testing.T, p ChatsListParams) {
			if p.Kind != "group" || p.ActiveOnlyValue() || p.Query != "aile" || p.Limit != 500 || p.Offset != 20 {
				t.Fatalf("params = %+v", p)
			}
		}},
		{"limit above max reaches backend (clamped there)", `{"kind":"contact","limit":9000}`, 0, nil},
		{"missing kind", `{}`, CodeInvalidParams, nil},
		{"bad kind", `{"kind":"all"}`, CodeInvalidParams, nil},
		{"negative limit", `{"kind":"contact","limit":-1}`, CodeInvalidParams, nil},
		{"negative offset", `{"kind":"contact","offset":-5}`, CodeInvalidParams, nil},
		{"unknown field", `{"kind":"contact","active_only":true}`, CodeInvalidParams, nil},
		{"wrong type", `{"kind":"contact","activeOnly":"yes"}`, CodeInvalidParams, nil},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var got ChatsListParams
			b := &fakeBackend{chatsListFn: func(_ context.Context, p ChatsListParams) (ChatsListResult, error) {
				got = p
				return ChatsListResult{}, nil
			}}
			r := NewRouter(b, testLogger())
			res, code := rpc(t, r, `{"jsonrpc":"2.0","id":1,"method":"chats.list","params":`+tc.params+`}`)
			if code != tc.wantErrCode {
				t.Fatalf("code = %d, want %d", code, tc.wantErrCode)
			}
			if tc.wantErrCode != 0 {
				if b.lastCall() == "chats.list" {
					t.Fatal("backend must not be called on invalid params")
				}
				return
			}
			if !strings.Contains(string(res), `"items":[]`) || !strings.Contains(string(res), `"total":0`) {
				t.Fatalf("empty result must serialize as items [] and total 0: %s", res)
			}
			if tc.check != nil {
				tc.check(t, got)
			}
		})
	}

	// No params at all -> params required.
	r := NewRouter(&fakeBackend{}, testLogger())
	if _, code := rpc(t, r, `{"jsonrpc":"2.0","id":2,"method":"chats.list"}`); code != CodeInvalidParams {
		t.Fatalf("missing params code = %d", code)
	}
}

func TestChatsListWireNames(t *testing.T) {
	ts := int64(1700000000000)
	typed := int64(4200)
	b := &fakeBackend{chatsListFn: func(context.Context, ChatsListParams) (ChatsListResult, error) {
		return ChatsListResult{Total: 7, Items: []ChatSummary{{
			ID: "905321000001@s.whatsapp.net", Title: "Ali", Subtitle: "+90 532 100 00 01", SavedName: "Ali", PushName: "ali",
			Phone: "905321000001", IsSaved: true, LastActivityAt: &ts, LastState: "abandoned", LastTypedMs: &typed,
			LastSenderTitle: "Veli", Ghost: 1, Sent: 2, Audio: 3, Total: 6, Mode: "log", VIP: true,
		}, {
			ID: "1@g.us", IsGroup: true, Title: "Aile", Subtitle: "12 üye", MemberCount: 12,
		}}}, nil
	}}
	res, code := rpc(t, NewRouter(b, testLogger()), `{"jsonrpc":"2.0","id":1,"method":"chats.list","params":{"kind":"contact"}}`)
	if code != 0 {
		t.Fatalf("code %d", code)
	}
	var generic struct {
		Items []map[string]any `json:"items"`
		Total int              `json:"total"`
	}
	if err := json.Unmarshal(res, &generic); err != nil {
		t.Fatal(err)
	}
	if generic.Total != 7 || len(generic.Items) != 2 {
		t.Fatalf("result = %s", res)
	}
	for _, k := range []string{"id", "isGroup", "title", "subtitle", "savedName", "pushName", "phone", "isSaved", "lastActivityAt",
		"lastState", "lastSenderTitle", "lastTypedMs", "ghost", "sent", "audio", "total", "mode", "vip"} {
		if _, ok := generic.Items[0][k]; !ok {
			t.Errorf("chat summary missing key %q: %v", k, generic.Items[0])
		}
	}
	if generic.Items[1]["memberCount"] != float64(12) {
		t.Fatalf("group memberCount = %v", generic.Items[1]["memberCount"])
	}
	if _, ok := generic.Items[1]["lastActivityAt"]; ok {
		t.Fatal("lastActivityAt must be omitted when there is no activity")
	}
}

func TestGroupsPulseRouter(t *testing.T) {
	tests := []struct {
		name        string
		params      string
		wantErrCode int
	}{
		{"ok", `{"groupId":"120363000001@g.us"}`, 0},
		{"missing groupId", `{}`, CodeInvalidParams},
		{"blank groupId", `{"groupId":"  "}`, CodeInvalidParams},
		{"not a group jid", `{"groupId":"905321000001@s.whatsapp.net"}`, CodeInvalidParams},
		{"unknown field", `{"groupId":"1@g.us","extra":1}`, CodeInvalidParams},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			b := &fakeBackend{}
			_, code := rpc(t, NewRouter(b, testLogger()), `{"jsonrpc":"2.0","id":1,"method":"groups.pulse","params":`+tc.params+`}`)
			if code != tc.wantErrCode {
				t.Fatalf("code = %d, want %d", code, tc.wantErrCode)
			}
			if (b.lastCall() == "groups.pulse") != (tc.wantErrCode == 0) {
				t.Fatalf("backend call mismatch (last = %q)", b.lastCall())
			}
		})
	}
	if _, code := rpc(t, NewRouter(&fakeBackend{}, testLogger()), `{"jsonrpc":"2.0","id":2,"method":"groups.pulse"}`); code != CodeInvalidParams {
		t.Fatalf("missing params code = %d", code)
	}
}

func TestGroupsPulseWireShape(t *testing.T) {
	ms := int64(1700000000000)
	b := &fakeBackend{groupsPulseFn: func(_ context.Context, id string) (GroupPulse, error) {
		gp := GroupPulse{
			Group:   ChatSummary{ID: id, IsGroup: true, Title: "Aile", Subtitle: "3 üye", MemberCount: 3},
			Leaders: []MemberStat{{ID: "a@s.whatsapp.net", Title: "Ali", Subtitle: "x", IsSaved: true, Ghost: 2, Total: 3, LastActivityAt: &ms, Mode: "off"}},
			Busiest: &model.Busiest{Day: 2, Hour: 21},
		}
		gp.Heatmap[2][21] = 5
		return gp, nil
	}}
	res, code := rpc(t, NewRouter(b, testLogger()), `{"jsonrpc":"2.0","id":1,"method":"groups.pulse","params":{"groupId":"1@g.us"}}`)
	if code != 0 {
		t.Fatalf("code %d", code)
	}
	var raw map[string]json.RawMessage
	if err := json.Unmarshal(res, &raw); err != nil {
		t.Fatal(err)
	}
	for _, k := range []string{"group", "live", "leaders", "members", "heatmap", "busiest"} {
		if _, ok := raw[k]; !ok {
			t.Errorf("missing key %q in %s", k, res)
		}
	}
	if string(raw["live"]) != "[]" || string(raw["members"]) != "[]" {
		t.Fatalf("nil lists must serialize as []: live=%s members=%s", raw["live"], raw["members"])
	}
	var hm [][]int
	if err := json.Unmarshal(raw["heatmap"], &hm); err != nil {
		t.Fatal(err)
	}
	if len(hm) != 7 || len(hm[0]) != 24 || hm[2][21] != 5 {
		t.Fatalf("heatmap shape = %dx%d, [2][21]=%d", len(hm), len(hm[0]), hm[2][21])
	}
	var busiest model.Busiest
	if err := json.Unmarshal(raw["busiest"], &busiest); err != nil || busiest != (model.Busiest{Day: 2, Hour: 21}) {
		t.Fatalf("busiest = %s", raw["busiest"])
	}
	var leaders []map[string]any
	_ = json.Unmarshal(raw["leaders"], &leaders)
	for _, k := range []string{"id", "title", "subtitle", "isSaved", "ghost", "sent", "audio", "total", "lastActivityAt", "mode"} {
		if _, ok := leaders[0][k]; !ok {
			t.Errorf("member stat missing key %q", k)
		}
	}
}

func TestChatsGetRouter(t *testing.T) {
	tests := []struct {
		name        string
		params      string
		wantErrCode int
		wantID      string
	}{
		{"pn jid", `{"id":"905321000001@s.whatsapp.net"}`, 0, "905321000001@s.whatsapp.net"},
		{"lid", `{"id":"555001@lid"}`, 0, "555001@lid"},
		{"group jid", `{"id":"120363000001@g.us"}`, 0, "120363000001@g.us"},
		{"missing id", `{}`, CodeInvalidParams, ""},
		{"empty id", `{"id":""}`, CodeInvalidParams, ""},
		{"blank id", `{"id":"   "}`, CodeInvalidParams, ""},
		{"not a jid", `{"id":"905321000001"}`, CodeInvalidParams, ""},
		{"empty user", `{"id":"@s.whatsapp.net"}`, CodeInvalidParams, ""},
		{"unknown domain", `{"id":"123@example.com"}`, CodeInvalidParams, ""},
		{"unknown field", `{"id":"1@g.us","extra":1}`, CodeInvalidParams, ""},
		{"wrong type", `{"id":123}`, CodeInvalidParams, ""},
	}
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			var gotID string
			b := &fakeBackend{chatsGetFn: func(_ context.Context, id string) (ChatSummary, error) {
				gotID = id
				return ChatSummary{ID: id, Title: "Test"}, nil
			}}
			_, code := rpc(t, NewRouter(b, testLogger()), `{"jsonrpc":"2.0","id":1,"method":"chats.get","params":`+tc.params+`}`)
			if code != tc.wantErrCode {
				t.Fatalf("code = %d, want %d", code, tc.wantErrCode)
			}
			if tc.wantErrCode != 0 {
				if b.lastCall() == "chats.get" {
					t.Fatal("backend must not be called on invalid params")
				}
				return
			}
			if gotID != tc.wantID {
				t.Fatalf("backend id = %q, want %q", gotID, tc.wantID)
			}
		})
	}

	if _, code := rpc(t, NewRouter(&fakeBackend{}, testLogger()), `{"jsonrpc":"2.0","id":2,"method":"chats.get"}`); code != CodeInvalidParams {
		t.Fatalf("missing params code = %d", code)
	}
}

func TestChatsGetWireShape(t *testing.T) {
	ts := int64(1700000000000)
	typed := int64(4200)
	b := &fakeBackend{chatsGetFn: func(_ context.Context, id string) (ChatSummary, error) {
		return ChatSummary{
			ID: id, Title: "Ali", Subtitle: "+90 532 100 00 01", SavedName: "Ali", PushName: "ali",
			Phone: "905321000001", IsSaved: true, LastActivityAt: &ts, LastState: "abandoned", LastTypedMs: &typed,
			LastSenderTitle: "Ali", Ghost: 1, Sent: 2, Audio: 3, Total: 6, Mode: "log", VIP: true,
		}, nil
	}}
	res, code := rpc(t, NewRouter(b, testLogger()), `{"jsonrpc":"2.0","id":1,"method":"chats.get","params":{"id":"905321000001@s.whatsapp.net"}}`)
	if code != 0 {
		t.Fatalf("code %d", code)
	}
	var m map[string]any
	if err := json.Unmarshal(res, &m); err != nil {
		t.Fatal(err)
	}
	for _, k := range []string{"id", "isGroup", "title", "subtitle", "savedName", "pushName", "phone", "isSaved", "lastActivityAt",
		"lastState", "lastSenderTitle", "lastTypedMs", "ghost", "sent", "audio", "total", "mode", "vip"} {
		if _, ok := m[k]; !ok {
			t.Errorf("chat summary missing key %q: %s", k, res)
		}
	}
}
