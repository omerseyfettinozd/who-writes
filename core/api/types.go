// Package api implements the transport-agnostic JSON-RPC 2.0 router, wire DTOs,
// and loopback WebSocket server described in docs/ARCHITECTURE.md §9.
package api

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"

	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/store"
)

// JSON-RPC 2.0 and application error codes (ARCHITECTURE §9).
const (
	CodeParseError     = -32700
	CodeInvalidRequest = -32600
	CodeMethodNotFound = -32601
	CodeInvalidParams  = -32602
	CodeInternalError  = -32603

	CodeUnpaired      = 1001
	CodeAlreadyPaired = 1002
	CodeWhatsApp      = 1003
)

// Server-to-client JSON-RPC notification methods (ARCHITECTURE §9.3).
const (
	EventStatusChanged   = "status.changed"
	EventPairQR          = "pair.qr"
	EventPairCode        = "pair.code"
	EventPairSuccess     = "pair.success"
	EventSessionUpsert   = "session.upsert"
	EventNotifyShow      = "notify.show"
	EventNotifyDismiss   = "notify.dismiss"
	EventContactsChanged = "contacts.changed"
)

// RPCError represents a JSON-RPC 2.0 error object.
type RPCError struct {
	Code    int    `json:"code"`
	Message string `json:"message"`
	Data    any    `json:"data,omitempty"`
}

func (e *RPCError) Error() string {
	return fmt.Sprintf("rpc error %d: %s", e.Code, e.Message)
}

// NewError builds an RPCError with the given code and message.
func NewError(code int, msg string) *RPCError {
	return &RPCError{Code: code, Message: msg}
}

// Event is an asynchronous server-to-client notification (ARCHITECTURE §9.3).
type Event struct {
	Method string
	Params any
}

type rpcNotification struct {
	JSONRPC string `json:"jsonrpc"`
	Method  string `json:"method"`
	Params  any    `json:"params"`
}

// EncodeEvent serializes an Event as a JSON-RPC 2.0 notification (no id).
func EncodeEvent(ev Event) ([]byte, error) {
	params := ev.Params
	if params == nil {
		params = struct{}{}
	}
	b, err := json.Marshal(rpcNotification{
		JSONRPC: "2.0",
		Method:  ev.Method,
		Params:  params,
	})
	if err != nil {
		return nil, fmt.Errorf("api: encode event %s: %w", ev.Method, err)
	}
	return b, nil
}

// ---------- Wire DTOs (ARCHITECTURE §9.1 & §9.2) ----------

// SessionDTO is the wire representation of a typing session with Unix ms times.
type SessionDTO struct {
	ID         string `json:"id"`
	ChatID     string `json:"chatId"`
	SenderID   string `json:"senderId"`
	IsGroup    bool   `json:"isGroup"`
	ChatName   string `json:"chatName"`   // = chatTitle (backward compatibility)
	SenderName string `json:"senderName"` // = senderTitle (backward compatibility)
	// Title/subtitle follow DESIGN v2.1 §B (model.Describe).
	SenderTitle    string `json:"senderTitle"`
	SenderSubtitle string `json:"senderSubtitle"`
	ChatTitle      string `json:"chatTitle"`
	Media          string `json:"media"`
	State          string `json:"state"`
	Reason         string `json:"reason"`
	StartedAt      int64  `json:"startedAt"`
	LastSignalAt   int64  `json:"lastSignalAt"`
	PausedAt       *int64 `json:"pausedAt,omitempty"`
	EndedAt        *int64 `json:"endedAt,omitempty"`
	Signals        int    `json:"signals"`
	TypedMs        int64  `json:"typedMs"`
	Notified       bool   `json:"notified"`
}

// ToSessionDTO converts a store.SessionRow into its JSON-RPC wire representation.
func ToSessionDTO(row store.SessionRow) SessionDTO {
	dto := SessionDTO{
		ID:             row.ID,
		ChatID:         row.ChatID,
		SenderID:       row.SenderID,
		IsGroup:        row.IsGroup,
		ChatName:       row.ChatTitle,
		SenderName:     row.SenderTitle,
		SenderTitle:    row.SenderTitle,
		SenderSubtitle: row.SenderSubtitle,
		ChatTitle:      row.ChatTitle,
		Media:          row.Media,
		State:          row.State,
		Reason:         row.Reason,
		StartedAt:      row.StartedAt.UnixMilli(),
		LastSignalAt:   row.LastSignalAt.UnixMilli(),
		Signals:        row.Signals,
		TypedMs:        row.TypedMs,
		Notified:       row.Notified,
	}
	if row.PausedAt != nil {
		ms := row.PausedAt.UnixMilli()
		dto.PausedAt = &ms
	}
	if row.EndedAt != nil {
		ms := row.EndedAt.UnixMilli()
		dto.EndedAt = &ms
	}
	return dto
}

// CountsDTO aggregates session totals for a time window.
type CountsDTO struct {
	Total int `json:"total"`
	Ghost int `json:"ghost"`
	Sent  int `json:"sent"`
	Audio int `json:"audio"`
}

// RankedContactDTO is an entry in the top-ghosters leaderboard.
type RankedContactDTO struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Count int    `json:"count"`
}

// OverviewDTO is the wire response for stats.overview.
type OverviewDTO struct {
	Today       CountsDTO          `json:"today"`
	Week        CountsDTO          `json:"week"`
	TopGhosters []RankedContactDTO `json:"topGhosters"`
}

// ToOverviewDTO converts store.Overview into OverviewDTO.
func ToOverviewDTO(ov store.Overview) OverviewDTO {
	top := make([]RankedContactDTO, len(ov.TopGhosters))
	for i, r := range ov.TopGhosters {
		top[i] = RankedContactDTO{
			ID:    r.ID,
			Name:  r.Name,
			Count: r.Count,
		}
	}
	return OverviewDTO{
		Today: CountsDTO{
			Total: ov.Today.Total,
			Ghost: ov.Today.Ghost,
			Sent:  ov.Today.Sent,
			Audio: ov.Today.Audio,
		},
		Week: CountsDTO{
			Total: ov.Week.Total,
			Ghost: ov.Week.Ghost,
			Sent:  ov.Week.Sent,
			Audio: ov.Week.Audio,
		},
		TopGhosters: top,
	}
}

// ContactStatsDTO is the wire response for stats.contact (times in Unix ms).
type ContactStatsDTO struct {
	Total            int     `json:"total"`
	Ghost            int     `json:"ghost"`
	Sent             int     `json:"sent"`
	Audio            int     `json:"audio"`
	Blip             int     `json:"blip"`
	AvgTypedMs       int64   `json:"avgTypedMs"`
	LongestTypedMs   int64   `json:"longestTypedMs"`
	HourHistogram    [24]int `json:"hourHistogram"`
	DayHistogram     [7]int  `json:"dayHistogram"`
	LastSeenTypingAt *int64  `json:"lastSeenTypingAt"`
}

// ToContactStatsDTO converts store.ContactStats into ContactStatsDTO.
func ToContactStatsDTO(cs store.ContactStats) ContactStatsDTO {
	dto := ContactStatsDTO{
		Total:          cs.Total,
		Ghost:          cs.Ghost,
		Sent:           cs.Sent,
		Audio:          cs.Audio,
		Blip:           cs.Blip,
		AvgTypedMs:     cs.AvgTypedMs,
		LongestTypedMs: cs.LongestTypedMs,
		HourHistogram:  cs.HourHistogram,
		DayHistogram:   cs.DayHistogram,
	}
	if cs.LastSeenTypingAt != nil {
		ms := cs.LastSeenTypingAt.UnixMilli()
		dto.LastSeenTypingAt = &ms
	}
	return dto
}

// ---------- Method params & results ----------

// OKResult is the standard acknowledgment payload {ok: true}.
type OKResult struct {
	OK bool `json:"ok"`
}

// AuthParams is the params payload for the auth method.
type AuthParams struct {
	Token string `json:"token"`
}

// PairStartParams is the params payload for pair.start.
type PairStartParams struct {
	Method string `json:"method"`
	Phone  string `json:"phone,omitempty"`
}

// SessionsListParams is the params payload for sessions.list.
type SessionsListParams struct {
	Filter   string `json:"filter,omitempty"`
	Query    string `json:"query,omitempty"`
	ChatID   string `json:"chatId,omitempty"`
	SenderID string `json:"senderId,omitempty"`
	Before   *int64 `json:"before,omitempty"`
	// BeforeID is an optional tie-breaker for Before (id of the last item of
	// the previous page); it makes paging robust when sessions share a ms.
	BeforeID string `json:"beforeId,omitempty"`
	Limit    int    `json:"limit,omitempty"`
}

// SessionsListResult is the result payload for sessions.list.
type SessionsListResult struct {
	Items      []SessionDTO `json:"items"`
	NextBefore *int64       `json:"nextBefore"`
	// NextBeforeID accompanies NextBefore; clients pass it back as beforeId.
	NextBeforeID *string `json:"nextBeforeId,omitempty"`
}

// SessionsDeleteParams is the params payload for sessions.delete.
type SessionsDeleteParams struct {
	IDs []string `json:"ids,omitempty"`
	All bool     `json:"all,omitempty"`
}

// SessionsDeleteResult is the result payload for sessions.delete.
type SessionsDeleteResult struct {
	Deleted int `json:"deleted"`
}

// StatsOverviewParams is the params payload for stats.overview.
type StatsOverviewParams struct {
	SinceMs *int64 `json:"sinceMs,omitempty"`
}

// StatsContactParams is the params payload for stats.contact.
type StatsContactParams struct {
	ID string `json:"id"`
}

// ContactsListParams is the params payload for contacts.list.
type ContactsListParams struct {
	Query  string `json:"query,omitempty"`
	Kind   string `json:"kind,omitempty"`
	Sort   string `json:"sort,omitempty"`
	Limit  int    `json:"limit,omitempty"`
	Offset int    `json:"offset,omitempty"`
}

// ContactsListResult is the result payload for contacts.list and groups.participants.
type ContactsListResult struct {
	Items []model.Contact `json:"items"`
}

// GroupParticipantsParams is the params payload for groups.participants.
type GroupParticipantsParams struct {
	GroupID string `json:"groupId"`
}

// ChatSummary and MemberStat are the v2.1 wire types (docs/ARCHITECTURE.md §9.4).
type (
	ChatSummary = model.ChatSummary
	MemberStat  = model.MemberStat
)

// Limits of chats.list.
const (
	ChatsDefaultLimit = 100
	ChatsMaxLimit     = 500
)

// ChatsListParams is the params payload for chats.list. ActiveOnly defaults to
// true when omitted.
type ChatsListParams struct {
	Kind       string `json:"kind"`
	ActiveOnly *bool  `json:"activeOnly,omitempty"`
	Query      string `json:"query,omitempty"`
	Limit      int    `json:"limit,omitempty"`
	Offset     int    `json:"offset,omitempty"`
}

// ActiveOnlyValue returns ActiveOnly with its default (true).
func (p ChatsListParams) ActiveOnlyValue() bool { return p.ActiveOnly == nil || *p.ActiveOnly }

// ChatsListResult is the result payload for chats.list.
type ChatsListResult struct {
	Items []ChatSummary `json:"items"`
	Total int           `json:"total"`
}

// ChatsGetParams is the params payload for chats.get.
type ChatsGetParams struct {
	ID string `json:"id"`
}

// GroupsPulseParams is the params payload for groups.pulse.
type GroupsPulseParams struct {
	GroupID string `json:"groupId"`
}

// GroupPulse is the result payload for groups.pulse.
type GroupPulse struct {
	Group   ChatSummary    `json:"group"`
	Live    []SessionDTO   `json:"live"`
	Leaders []MemberStat   `json:"leaders"`
	Members []MemberStat   `json:"members"`
	Heatmap [7][24]int     `json:"heatmap"` // 0 = Monday, service-local hours
	Busiest *model.Busiest `json:"busiest,omitempty"`
}

// RulesListResult is the result payload for rules.list.
type RulesListResult struct {
	Items []model.Rule `json:"items"`
}

// RuleDeleteParams is the params payload for rules.delete.
type RuleDeleteParams struct {
	ID string `json:"id"`
}

// NotifyTestParams is the params payload for notify.test.
type NotifyTestParams struct {
	Kind string `json:"kind"`
}

// DataExportParams is the params payload for data.export.
type DataExportParams struct {
	Format string `json:"format"`
}

// DataExportResult is the result payload for data.export.
type DataExportResult struct {
	Path    string `json:"path,omitempty"`
	Content string `json:"content,omitempty"`
}

// ---------- Event param payloads (§9.3) ----------

// PairQRParams is the params payload for pair.qr events.
type PairQRParams struct {
	Code string `json:"code"`
}

// PairCodeParams is the params payload for pair.code events.
type PairCodeParams struct {
	Code string `json:"code"`
}

// PairSuccessParams is the params payload for pair.success events.
type PairSuccessParams struct {
	Me model.Me `json:"me"`
}

// NotifyDismissParams is the params payload for notify.dismiss events.
type NotifyDismissParams struct {
	Key string `json:"key"`
}

// ---------- Backend interface ----------

// Backend implements every JSON-RPC method listed in docs/ARCHITECTURE.md §9.1
// (except transport-level auth, handled by Server).
type Backend interface {
	Status(ctx context.Context) (model.Status, error)
	PairStart(ctx context.Context, method, phone string) error
	PairCancel(ctx context.Context) error
	AccountLogout(ctx context.Context) error
	SessionsList(ctx context.Context, p SessionsListParams) (SessionsListResult, error)
	SessionsDelete(ctx context.Context, ids []string, all bool) (int, error)
	StatsOverview(ctx context.Context, sinceMs *int64) (OverviewDTO, error)
	StatsContact(ctx context.Context, id string) (ContactStatsDTO, error)
	ContactsList(ctx context.Context, p ContactsListParams) ([]model.Contact, error)
	GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error)
	ChatsList(ctx context.Context, p ChatsListParams) (ChatsListResult, error)
	ChatsGet(ctx context.Context, id string) (ChatSummary, error)
	GroupsPulse(ctx context.Context, groupID string) (GroupPulse, error)
	RulesList(ctx context.Context) ([]model.Rule, error)
	RulesSet(ctx context.Context, r model.Rule) (model.Rule, error)
	RulesDelete(ctx context.Context, id string) error
	SettingsGet(ctx context.Context) (model.Settings, error)
	SettingsSet(ctx context.Context, patch json.RawMessage) (model.Settings, error)
	NotifyTest(ctx context.Context, kind string) error
	DataExport(ctx context.Context, format string) (DataExportResult, error)
}

// mapError translates an error returned by Backend into an *RPCError.
func mapError(err error) *RPCError {
	if err == nil {
		return nil
	}
	var rpcErr *RPCError
	if errors.As(err, &rpcErr) {
		return rpcErr
	}
	if errors.Is(err, store.ErrInvalidInput) {
		return NewError(CodeInvalidParams, err.Error())
	}
	if errors.Is(err, store.ErrNotFound) {
		return NewError(CodeInvalidParams, err.Error())
	}
	return NewError(CodeInternalError, err.Error())
}
