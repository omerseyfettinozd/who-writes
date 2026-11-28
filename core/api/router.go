package api

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"strings"

	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
)

// Router dispatches JSON-RPC 2.0 requests to a Backend.
type Router struct {
	b   Backend
	log *slog.Logger
}

// NewRouter constructs a JSON-RPC 2.0 Router backed by b.
func NewRouter(b Backend, log *slog.Logger) *Router {
	if log == nil {
		log = slog.Default()
	}
	return &Router{b: b, log: log}
}

type rpcRequest struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id,omitempty"`
	Method  string          `json:"method"`
	Params  json.RawMessage `json:"params,omitempty"`
}

type rpcSuccessResponse struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Result  any             `json:"result"`
}

type rpcErrorResponse struct {
	JSONRPC string          `json:"jsonrpc"`
	ID      json.RawMessage `json:"id"`
	Error   *RPCError       `json:"error"`
}

var nullID = json.RawMessage("null")

// Handle processes a single JSON-RPC 2.0 request envelope and returns the
// JSON-encoded response. When the request is a notification (no id field),
// Handle still executes the method and returns nil.
func (r *Router) Handle(ctx context.Context, request []byte) []byte {
	trimmed := bytes.TrimSpace(request)
	if len(trimmed) == 0 || trimmed[0] != '{' {
		return encodeError(nullID, NewError(CodeParseError, "invalid JSON"))
	}

	var req rpcRequest
	if err := json.Unmarshal(trimmed, &req); err != nil {
		return encodeError(nullID, NewError(CodeParseError, fmt.Sprintf("invalid JSON: %v", err)))
	}

	isNotification := len(req.ID) == 0
	respID := req.ID
	if isNotification {
		respID = nullID
	}

	if req.JSONRPC != "2.0" || strings.TrimSpace(req.Method) == "" {
		return encodeError(respID, NewError(CodeInvalidRequest, "invalid JSON-RPC 2.0 request"))
	}

	if r.b == nil && req.Method != "auth" {
		if isNotification {
			return nil
		}
		return encodeError(respID, NewError(CodeInternalError, "backend unavailable"))
	}

	result, rpcErr := r.dispatch(ctx, req.Method, req.Params)
	if isNotification {
		return nil
	}
	if rpcErr != nil {
		return encodeError(respID, rpcErr)
	}
	return encodeSuccess(respID, result)
}

func (r *Router) dispatch(ctx context.Context, method string, rawParams json.RawMessage) (any, *RPCError) {
	switch method {
	case "auth":
		var p AuthParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if strings.TrimSpace(p.Token) == "" {
			return nil, NewError(CodeInvalidParams, "token is required")
		}
		return OKResult{OK: true}, nil

	case "status.get":
		if err := expectEmptyParams(rawParams); err != nil {
			return nil, err
		}
		st, err := r.b.Status(ctx)
		if err != nil {
			return nil, mapError(err)
		}
		return st, nil

	case "pair.start":
		var p PairStartParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		switch p.Method {
		case "qr":
			if err := r.b.PairStart(ctx, "qr", ""); err != nil {
				return nil, mapError(err)
			}
			return OKResult{OK: true}, nil
		case "code":
			phone := strings.TrimSpace(p.Phone)
			if phone == "" {
				return nil, NewError(CodeInvalidParams, "phone is required for code pairing")
			}
			if err := r.b.PairStart(ctx, "code", phone); err != nil {
				return nil, mapError(err)
			}
			return OKResult{OK: true}, nil
		default:
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid pair method %q (expected \"qr\" or \"code\")", p.Method))
		}

	case "pair.cancel":
		if err := expectEmptyParams(rawParams); err != nil {
			return nil, err
		}
		if err := r.b.PairCancel(ctx); err != nil {
			return nil, mapError(err)
		}
		return OKResult{OK: true}, nil

	case "account.logout":
		if err := expectEmptyParams(rawParams); err != nil {
			return nil, err
		}
		if err := r.b.AccountLogout(ctx); err != nil {
			return nil, mapError(err)
		}
		return OKResult{OK: true}, nil

	case "sessions.list":
		var p SessionsListParams
		if err := decodeParams(rawParams, &p, false); err != nil {
			return nil, err
		}
		switch p.Filter {
		case "", "all", "ghost", "sent", "audio", "groups", "live":
		default:
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid filter %q", p.Filter))
		}
		if p.Limit < 0 {
			return nil, NewError(CodeInvalidParams, "limit must be >= 0")
		}
		if p.Before != nil && *p.Before < 0 {
			return nil, NewError(CodeInvalidParams, "before must be >= 0")
		}
		res, err := r.b.SessionsList(ctx, p)
		if err != nil {
			return nil, mapError(err)
		}
		if res.Items == nil {
			res.Items = make([]SessionDTO, 0)
		}
		return res, nil

	case "sessions.delete":
		var p SessionsDeleteParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if !p.All && len(p.IDs) == 0 {
			return nil, NewError(CodeInvalidParams, "ids or all=true is required")
		}
		n, err := r.b.SessionsDelete(ctx, p.IDs, p.All)
		if err != nil {
			return nil, mapError(err)
		}
		return SessionsDeleteResult{Deleted: n}, nil

	case "stats.overview":
		var p StatsOverviewParams
		if err := decodeParams(rawParams, &p, false); err != nil {
			return nil, err
		}
		if p.SinceMs != nil && *p.SinceMs < 0 {
			return nil, NewError(CodeInvalidParams, "sinceMs must be >= 0")
		}
		ov, err := r.b.StatsOverview(ctx, p.SinceMs)
		if err != nil {
			return nil, mapError(err)
		}
		if ov.TopGhosters == nil {
			ov.TopGhosters = make([]RankedContactDTO, 0)
		}
		return ov, nil

	case "stats.contact":
		var p StatsContactParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if strings.TrimSpace(p.ID) == "" {
			return nil, NewError(CodeInvalidParams, "id is required")
		}
		cs, err := r.b.StatsContact(ctx, p.ID)
		if err != nil {
			return nil, mapError(err)
		}
		return cs, nil

	case "contacts.list":
		var p ContactsListParams
		if err := decodeParams(rawParams, &p, false); err != nil {
			return nil, err
		}
		switch p.Kind {
		case "", "all", "contact", "group", "ruled":
		default:
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid kind %q", p.Kind))
		}
		switch p.Sort {
		case "", "name", "ghost", "recent":
		default:
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid sort %q", p.Sort))
		}
		if p.Limit < 0 {
			return nil, NewError(CodeInvalidParams, "limit must be >= 0")
		}
		if p.Offset < 0 {
			return nil, NewError(CodeInvalidParams, "offset must be >= 0")
		}
		items, err := r.b.ContactsList(ctx, p)
		if err != nil {
			return nil, mapError(err)
		}
		if items == nil {
			items = make([]model.Contact, 0)
		}
		return ContactsListResult{Items: items}, nil

	case "groups.participants":
		var p GroupParticipantsParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if strings.TrimSpace(p.GroupID) == "" {
			return nil, NewError(CodeInvalidParams, "groupId is required")
		}
		items, err := r.b.GroupParticipants(ctx, p.GroupID)
		if err != nil {
			return nil, mapError(err)
		}
		if items == nil {
			items = make([]model.Contact, 0)
		}
		return ContactsListResult{Items: items}, nil

	case "chats.list":
		var p ChatsListParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		switch p.Kind {
		case "contact", "group":
		default:
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid kind %q (want \"contact\" or \"group\")", p.Kind))
		}
		if p.Limit < 0 {
			return nil, NewError(CodeInvalidParams, "limit must be >= 0")
		}
		if p.Offset < 0 {
			return nil, NewError(CodeInvalidParams, "offset must be >= 0")
		}
		res, err := r.b.ChatsList(ctx, p)
		if err != nil {
			return nil, mapError(err)
		}
		if res.Items == nil {
			res.Items = make([]ChatSummary, 0)
		}
		return res, nil

	case "chats.get":
		var p ChatsGetParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if !store.IsValidChatID(p.ID) {
			return nil, NewError(CodeInvalidParams, "invalid chat id")
		}
		sum, err := r.b.ChatsGet(ctx, p.ID)
		if err != nil {
			return nil, mapError(err)
		}
		return sum, nil

	case "groups.pulse":
		var p GroupsPulseParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if strings.TrimSpace(p.GroupID) == "" {
			return nil, NewError(CodeInvalidParams, "groupId is required")
		}
		if !strings.HasSuffix(p.GroupID, "@g.us") {
			return nil, NewError(CodeInvalidParams, "groupId must be a group JID (…@g.us)")
		}
		gp, err := r.b.GroupsPulse(ctx, p.GroupID)
		if err != nil {
			return nil, mapError(err)
		}
		if gp.Live == nil {
			gp.Live = make([]SessionDTO, 0)
		}
		if gp.Leaders == nil {
			gp.Leaders = make([]MemberStat, 0)
		}
		if gp.Members == nil {
			gp.Members = make([]MemberStat, 0)
		}
		return gp, nil

	case "rules.list":
		if err := expectEmptyParams(rawParams); err != nil {
			return nil, err
		}
		items, err := r.b.RulesList(ctx)
		if err != nil {
			return nil, mapError(err)
		}
		if items == nil {
			items = make([]model.Rule, 0)
		}
		return RulesListResult{Items: items}, nil

	case "rules.set":
		var p model.Rule
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if !isValidMode(p.Mode) {
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid mode %q", p.Mode))
		}
		if strings.TrimSpace(p.GroupID) == "" && strings.TrimSpace(p.ContactID) == "" {
			return nil, NewError(CodeInvalidParams, "groupId or contactId is required")
		}
		saved, err := r.b.RulesSet(ctx, p)
		if err != nil {
			return nil, mapError(err)
		}
		return saved, nil

	case "rules.delete":
		var p RuleDeleteParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if strings.TrimSpace(p.ID) == "" {
			return nil, NewError(CodeInvalidParams, "id is required")
		}
		if err := r.b.RulesDelete(ctx, p.ID); err != nil {
			return nil, mapError(err)
		}
		return OKResult{OK: true}, nil

	case "settings.get":
		if err := expectEmptyParams(rawParams); err != nil {
			return nil, err
		}
		s, err := r.b.SettingsGet(ctx)
		if err != nil {
			return nil, mapError(err)
		}
		return s, nil

	case "settings.set":
		trimmed := bytes.TrimSpace(rawParams)
		if len(trimmed) == 0 || trimmed[0] != '{' {
			return nil, NewError(CodeInvalidParams, "settings patch must be a JSON object")
		}
		if !json.Valid(trimmed) {
			return nil, NewError(CodeInvalidParams, "invalid settings JSON")
		}
		s, err := r.b.SettingsSet(ctx, trimmed)
		if err != nil {
			return nil, mapError(err)
		}
		return s, nil

	case "notify.test":
		var p NotifyTestParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if p.Kind != model.KindTyping && p.Kind != model.KindGhost {
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid notify kind %q (expected \"typing\" or \"ghost\")", p.Kind))
		}
		if err := r.b.NotifyTest(ctx, p.Kind); err != nil {
			return nil, mapError(err)
		}
		return OKResult{OK: true}, nil

	case "data.export":
		var p DataExportParams
		if err := decodeParams(rawParams, &p, true); err != nil {
			return nil, err
		}
		if p.Format != "json" && p.Format != "csv" {
			return nil, NewError(CodeInvalidParams, fmt.Sprintf("invalid export format %q (expected \"json\" or \"csv\")", p.Format))
		}
		res, err := r.b.DataExport(ctx, p.Format)
		if err != nil {
			return nil, mapError(err)
		}
		return res, nil

	default:
		return nil, NewError(CodeMethodNotFound, fmt.Sprintf("unknown method %q", method))
	}
}

func isValidMode(mode string) bool {
	switch mode {
	case model.ModeAll, model.ModeGhost, model.ModeLog, model.ModeOff:
		return true
	default:
		return false
	}
}

func expectEmptyParams(raw json.RawMessage) *RPCError {
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 || bytes.Equal(trimmed, []byte("null")) {
		return nil
	}
	if trimmed[0] != '{' {
		return NewError(CodeInvalidParams, "params must be empty or a JSON object")
	}
	var m map[string]json.RawMessage
	if err := json.Unmarshal(trimmed, &m); err != nil {
		return NewError(CodeInvalidParams, fmt.Sprintf("invalid params: %v", err))
	}
	return nil
}

func decodeParams(raw json.RawMessage, dst any, required bool) *RPCError {
	trimmed := bytes.TrimSpace(raw)
	if len(trimmed) == 0 || bytes.Equal(trimmed, []byte("null")) {
		if required {
			return NewError(CodeInvalidParams, "params object is required")
		}
		return nil
	}
	if trimmed[0] != '{' {
		return NewError(CodeInvalidParams, "params must be a JSON object")
	}
	dec := json.NewDecoder(bytes.NewReader(trimmed))
	dec.DisallowUnknownFields()
	if err := dec.Decode(dst); err != nil {
		return NewError(CodeInvalidParams, fmt.Sprintf("invalid params: %v", err))
	}
	if err := dec.Decode(&struct{}{}); !errors.Is(err, io.EOF) {
		return NewError(CodeInvalidParams, "unexpected trailing data in params")
	}
	return nil
}

func encodeSuccess(id json.RawMessage, result any) []byte {
	b, err := json.Marshal(rpcSuccessResponse{
		JSONRPC: "2.0",
		ID:      id,
		Result:  result,
	})
	if err != nil {
		return encodeError(id, NewError(CodeInternalError, fmt.Sprintf("marshal result: %v", err)))
	}
	return b
}

func encodeError(id json.RawMessage, rpcErr *RPCError) []byte {
	b, err := json.Marshal(rpcErrorResponse{
		JSONRPC: "2.0",
		ID:      id,
		Error:   rpcErr,
	})
	if err != nil {
		return []byte(`{"jsonrpc":"2.0","id":null,"error":{"code":-32603,"message":"internal marshal error"}}`)
	}
	return b
}
