package service

import (
	"bytes"
	"context"
	"encoding/csv"
	"encoding/json"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"slices"
	"strconv"
	"strings"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/notify"
	"github.com/omerseyfettinozd/who-writes/core/store"
	"github.com/omerseyfettinozd/who-writes/core/wa"
)

// Status implements api.Backend.
func (s *Service) Status(_ context.Context) (model.Status, error) {
	st := s.wa.Status()
	if st.Platform == "" {
		st.Platform = s.opts.Platform
	}
	if st.Version == "" {
		st.Version = s.opts.Version
	}
	return st, nil
}

// PairStart implements api.Backend.
func (s *Service) PairStart(ctx context.Context, method, phone string) error {
	var err error
	switch method {
	case "qr":
		err = s.wa.PairQR(ctx)
	case "code":
		err = s.wa.PairCode(ctx, phone)
	default:
		return api.NewError(api.CodeInvalidParams, fmt.Sprintf("unsupported pair method %q", method))
	}
	if err == nil {
		return nil
	}
	switch {
	case errors.Is(err, wa.ErrAlreadyPaired):
		return api.NewError(api.CodeAlreadyPaired, err.Error())
	case errors.Is(err, wa.ErrInvalidPhone):
		return api.NewError(api.CodeInvalidParams, err.Error())
	default:
		return api.NewError(api.CodeWhatsApp, err.Error())
	}
}

// PairCancel implements api.Backend.
func (s *Service) PairCancel(_ context.Context) error {
	s.wa.CancelPair()
	return nil
}

// AccountLogout implements api.Backend.
func (s *Service) AccountLogout(ctx context.Context) error {
	if s.wa.Status().Conn == model.ConnUnpaired {
		return api.NewError(api.CodeUnpaired, "not paired")
	}
	if err := s.wa.Logout(ctx); err != nil {
		return api.NewError(api.CodeWhatsApp, err.Error())
	}
	return nil
}

// SessionsList implements api.Backend.
func (s *Service) SessionsList(ctx context.Context, p api.SessionsListParams) (api.SessionsListResult, error) {
	q := store.ListQuery{
		Filter:   p.Filter,
		Query:    p.Query,
		ChatID:   p.ChatID,
		SenderID: p.SenderID,
		Limit:    p.Limit,
	}
	if p.Before != nil {
		q.Before = time.UnixMilli(*p.Before).UTC()
		q.BeforeID = p.BeforeID
	}

	rows, nextBefore, err := s.store.ListSessions(ctx, q)
	if err != nil {
		return api.SessionsListResult{}, fmt.Errorf("service: list sessions: %w", err)
	}

	items := make([]api.SessionDTO, len(rows))
	for i, r := range rows {
		items[i] = api.ToSessionDTO(r)
	}
	var nextMs *int64
	var nextID *string
	if nextBefore != nil {
		ms := nextBefore.UnixMilli()
		nextMs = &ms
		if len(rows) > 0 {
			id := rows[len(rows)-1].ID
			nextID = &id
		}
	}
	return api.SessionsListResult{
		Items:        items,
		NextBefore:   nextMs,
		NextBeforeID: nextID,
	}, nil
}

// SessionsDelete implements api.Backend.
func (s *Service) SessionsDelete(ctx context.Context, ids []string, all bool) (int, error) {
	n, err := s.store.DeleteSessions(ctx, ids, all)
	if err != nil {
		return 0, fmt.Errorf("service: delete sessions: %w", err)
	}
	return n, nil
}

// StatsOverview implements api.Backend.
//
// When sinceMs is given, the "week" counts cover [sinceMs, now) instead of the
// last 7 days (docs/DECISIONS.md).
func (s *Service) StatsOverview(ctx context.Context, sinceMs *int64) (api.OverviewDTO, error) {
	now := s.clock.Now()
	ov, err := s.store.Overview(ctx, now, s.loc)
	if err != nil {
		return api.OverviewDTO{}, fmt.Errorf("service: stats overview: %w", err)
	}
	if sinceMs != nil {
		c, err := s.store.CountsSince(ctx, time.UnixMilli(*sinceMs), now)
		if err != nil {
			return api.OverviewDTO{}, fmt.Errorf("service: stats overview since: %w", err)
		}
		ov.Week = c
	}
	return api.ToOverviewDTO(ov), nil
}

// StatsContact implements api.Backend.
func (s *Service) StatsContact(ctx context.Context, id string) (api.ContactStatsDTO, error) {
	cs, err := s.store.ContactStats(ctx, id, s.loc)
	if err != nil {
		return api.ContactStatsDTO{}, fmt.Errorf("service: stats contact %s: %w", id, err)
	}
	return api.ToContactStatsDTO(cs), nil
}

// ContactsList implements api.Backend.
func (s *Service) ContactsList(ctx context.Context, p api.ContactsListParams) ([]model.Contact, error) {
	items, err := s.store.ListContacts(ctx, store.ContactQuery{
		Query:  p.Query,
		Kind:   p.Kind,
		Sort:   p.Sort,
		Limit:  p.Limit,
		Offset: p.Offset,
	})
	if err != nil {
		return nil, fmt.Errorf("service: list contacts: %w", err)
	}
	return items, nil
}

// GroupParticipants implements api.Backend.
func (s *Service) GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error) {
	conn := s.wa.Status().Conn
	if conn == model.ConnUnpaired || conn == model.ConnLoggedOut {
		return nil, api.NewError(api.CodeUnpaired, "not paired")
	}

	participants, err := s.wa.GroupParticipants(ctx, groupID)
	if err != nil {
		return nil, api.NewError(api.CodeWhatsApp, err.Error())
	}

	ruleList, err := s.store.ListRules(ctx)
	if err != nil {
		return nil, fmt.Errorf("service: list rules for participants: %w", err)
	}
	participantRules := make(map[string]model.Rule)
	for _, r := range ruleList {
		if r.GroupID == groupID && r.ContactID != "" {
			participantRules[r.ContactID] = r
		}
	}

	for i := range participants {
		if existing, err := s.store.GetContact(ctx, participants[i].ID); err == nil {
			participants[i].GhostCount = existing.GhostCount
			if participants[i].Name == "" {
				participants[i].Name = existing.Name
			}
			if participants[i].PushName == "" {
				participants[i].PushName = existing.PushName
			}
		}
		if r, ok := participantRules[participants[i].ID]; ok {
			participants[i].Mode = r.Mode
			participants[i].VIP = r.VIP
		}
	}
	return participants, nil
}

// selfIDs returns the own account identities (PN JIDs) to hide from lists and exports.
func (s *Service) selfIDs() []string {
	me := s.wa.Status().Me
	if me == nil {
		return nil
	}
	var ids []string
	if me.JID != "" {
		ids = append(ids, me.JID)
		if digits := model.PhoneDigits(me.JID); digits != "" {
			pn := digits + "@s.whatsapp.net"
			if pn != me.JID {
				ids = append(ids, pn)
			}
		}
	}
	if phone := strings.TrimSpace(me.Phone); phone != "" {
		pn := phone + "@s.whatsapp.net"
		if !slices.Contains(ids, pn) {
			ids = append(ids, pn)
		}
	}
	return ids
}

func (s *Service) selfIdentityFilter(ctx context.Context) (func(string) bool, error) {
	me := s.wa.Status().Me
	if me == nil {
		return func(string) bool { return false }, nil
	}
	selfPhone := strings.TrimSpace(me.Phone)
	if selfPhone == "" && me.JID != "" {
		selfPhone = model.PhoneDigits(me.JID)
	}
	excluded, err := s.store.ExpandIdentities(ctx, s.selfIDs())
	if err != nil {
		return nil, fmt.Errorf("service: expand self identities: %w", err)
	}
	return func(id string) bool {
		if id == "" {
			return false
		}
		if _, ok := excluded[id]; ok {
			return true
		}
		return selfPhone != "" && model.PhoneDigits(id) == selfPhone
	}, nil
}

// ChatsList implements api.Backend (docs/ARCHITECTURE.md §9.4).
func (s *Service) ChatsList(ctx context.Context, p api.ChatsListParams) (api.ChatsListResult, error) {
	limit := p.Limit
	if limit <= 0 {
		limit = api.ChatsDefaultLimit
	}
	if limit > api.ChatsMaxLimit {
		limit = api.ChatsMaxLimit
	}
	items, total, err := s.store.ListChats(ctx, store.ChatsQuery{
		Kind:       p.Kind,
		ActiveOnly: p.ActiveOnlyValue(),
		Query:      p.Query,
		Limit:      limit,
		Offset:     p.Offset,
		ExcludeIDs: s.selfIDs(),
	})
	if err != nil {
		return api.ChatsListResult{}, fmt.Errorf("service: list chats: %w", err)
	}
	if items == nil {
		items = make([]api.ChatSummary, 0)
	}
	return api.ChatsListResult{Items: items, Total: total}, nil
}

// ChatsGet implements api.Backend (docs/ARCHITECTURE.md §9.4).
func (s *Service) ChatsGet(ctx context.Context, id string) (api.ChatSummary, error) {
	sum, err := s.store.GetChat(ctx, id)
	if err != nil {
		return api.ChatSummary{}, fmt.Errorf("service: get chat: %w", err)
	}
	return sum, nil
}

// GroupsPulse implements api.Backend (docs/ARCHITECTURE.md §9.4). Members come
// from stored sessions plus, when connected, the group's WhatsApp participants.
func (s *Service) GroupsPulse(ctx context.Context, groupID string) (api.GroupPulse, error) {
	var extra []model.Contact
	if conn := s.wa.Status().Conn; conn == model.ConnConnected {
		pctx, cancel := context.WithTimeout(ctx, 5*time.Second)
		participants, err := s.wa.GroupParticipants(pctx, groupID)
		cancel()
		if err != nil {
			s.log.Debug("group participants unavailable for pulse", "error", err)
		} else {
			extra = participants
		}
	}
	data, err := s.store.GroupPulse(ctx, groupID, s.loc, extra, s.selfIDs())
	if err != nil {
		return api.GroupPulse{}, fmt.Errorf("service: group pulse: %w", err)
	}
	live := make([]api.SessionDTO, len(data.Live))
	for i, r := range data.Live {
		live[i] = api.ToSessionDTO(r)
	}
	return api.GroupPulse{
		Group:   data.Group,
		Live:    live,
		Leaders: data.Leaders,
		Members: data.Members,
		Heatmap: data.Heatmap,
		Busiest: data.Busiest,
	}, nil
}

// RulesList implements api.Backend.
func (s *Service) RulesList(ctx context.Context) ([]model.Rule, error) {
	items, err := s.store.ListRules(ctx)
	if err != nil {
		return nil, fmt.Errorf("service: list rules: %w", err)
	}
	return items, nil
}

// RulesSet implements api.Backend.
func (s *Service) RulesSet(ctx context.Context, r model.Rule) (model.Rule, error) {
	saved, err := s.store.SetRule(ctx, r)
	if err != nil {
		return model.Rule{}, fmt.Errorf("service: set rule: %w", err)
	}
	all, err := s.store.ListRules(ctx)
	if err != nil {
		return model.Rule{}, fmt.Errorf("service: reload rules: %w", err)
	}
	s.resolver.SetRules(all)
	return saved, nil
}

// RulesDelete implements api.Backend.
func (s *Service) RulesDelete(ctx context.Context, id string) error {
	if err := s.store.DeleteRule(ctx, id); err != nil {
		return fmt.Errorf("service: delete rule: %w", err)
	}
	all, err := s.store.ListRules(ctx)
	if err != nil {
		return fmt.Errorf("service: reload rules: %w", err)
	}
	s.resolver.SetRules(all)
	return nil
}

// SettingsGet implements api.Backend.
func (s *Service) SettingsGet(ctx context.Context) (model.Settings, error) {
	cfg, err := s.store.GetSettings(ctx)
	if err != nil {
		return model.Settings{}, fmt.Errorf("service: get settings: %w", err)
	}
	s.setSettings(cfg)
	return cfg, nil
}

// SettingsSet implements api.Backend.
func (s *Service) SettingsSet(ctx context.Context, patch json.RawMessage) (model.Settings, error) {
	updated, err := s.store.PatchSettings(ctx, patch)
	if err != nil {
		return model.Settings{}, fmt.Errorf("service: patch settings: %w", err)
	}
	s.setSettings(updated)
	s.engine.SetTiming(updated.Timing)
	return updated, nil
}

// NotifyTest implements api.Backend.
func (s *Service) NotifyTest(_ context.Context, kind string) error {
	if kind != model.KindTyping && kind != model.KindGhost {
		return api.NewError(api.CodeInvalidParams, fmt.Sprintf("invalid notify kind %q", kind))
	}
	settings := s.getSettings()
	now := s.clock.Now().In(s.loc)

	sender := "Ahmet"
	if settings.Language == "en" {
		sender = "Alex"
	}

	sess := model.Session{
		ID:           "test",
		ChatID:       "test@s.whatsapp.net",
		SenderID:     "test@s.whatsapp.net",
		IsGroup:      false,
		Media:        model.MediaText,
		StartedAt:    now.Add(-14 * time.Second),
		LastSignalAt: now,
		Signals:      3,
		TypedMs:      14_000,
		State:        model.SessionComposing,
	}
	if kind == model.KindGhost {
		ended := now
		sess.EndedAt = &ended
		sess.State = model.SessionAbandoned
	}

	n := notify.Format(kind, sess, notify.Names{Sender: sender, Loc: s.loc}, settings.Language)
	n.Silent = !settings.Sound
	if err := s.notifier.Show(n); err != nil {
		return fmt.Errorf("service: show test notification: %w", err)
	}
	return nil
}

type exportContactSummary struct {
	ID      string `json:"id"`
	Title   string `json:"title"`
	IsGroup bool   `json:"isGroup"`
}

type exportPayload struct {
	ExportedAt int64                  `json:"exportedAt"`
	Version    string                 `json:"version,omitempty"`
	Sessions   []api.SessionDTO       `json:"sessions"`
	Contacts   []exportContactSummary `json:"contacts"`
	Rules      []model.Rule           `json:"rules"`
	Settings   model.Settings         `json:"settings"`
}

// DataExport implements api.Backend.
func (s *Service) DataExport(ctx context.Context, format string) (api.DataExportResult, error) {
	if format != "json" && format != "csv" {
		return api.DataExportResult{}, api.NewError(api.CodeInvalidParams, fmt.Sprintf("invalid export format %q", format))
	}

	isSelf, err := s.selfIdentityFilter(ctx)
	if err != nil {
		return api.DataExportResult{}, err
	}

	sessions, err := s.loadAllSessions(ctx)
	if err != nil {
		return api.DataExportResult{}, err
	}
	sessions = filterSessionsExcluding(sessions, isSelf)

	var data []byte
	switch format {
	case "json":
		ruleList, err := s.store.ListRules(ctx)
		if err != nil {
			return api.DataExportResult{}, fmt.Errorf("service: export rules: %w", err)
		}
		settings, err := s.store.GetSettings(ctx)
		if err != nil {
			return api.DataExportResult{}, fmt.Errorf("service: export settings: %w", err)
		}
		payload := exportPayload{
			ExportedAt: s.clock.Now().UnixMilli(),
			Version:    s.opts.Version,
			Sessions:   sessions,
			Contacts:   buildExportContacts(sessions),
			Rules:      filterRulesExcluding(ruleList, isSelf),
			Settings:   settings,
		}
		data, err = json.MarshalIndent(payload, "", "  ")
		if err != nil {
			return api.DataExportResult{}, fmt.Errorf("service: marshal export json: %w", err)
		}

	case "csv":
		data, err = encodeSessionsCSV(sessions)
		if err != nil {
			return api.DataExportResult{}, fmt.Errorf("service: encode export csv: %w", err)
		}
	}

	if s.opts.Platform == "android" {
		return api.DataExportResult{Content: string(data)}, nil
	}

	if s.opts.DataDir == "" {
		return api.DataExportResult{}, fmt.Errorf("service: dataDir is required for desktop export")
	}
	exportsDir := filepath.Join(s.opts.DataDir, "exports")
	if err := os.MkdirAll(exportsDir, 0o700); err != nil {
		return api.DataExportResult{}, fmt.Errorf("service: create exports dir: %w", err)
	}
	stamp := s.clock.Now().In(s.loc).Format("2006-01-02-150405")
	filePath := filepath.Join(exportsDir, fmt.Sprintf("who-writes-%s.%s", stamp, format))
	if err := os.WriteFile(filePath, data, 0o600); err != nil {
		return api.DataExportResult{}, fmt.Errorf("service: write export file: %w", err)
	}
	return api.DataExportResult{Path: filePath}, nil
}

func filterSessionsExcluding(sessions []api.SessionDTO, exclude func(string) bool) []api.SessionDTO {
	if exclude == nil {
		return sessions
	}
	out := make([]api.SessionDTO, 0, len(sessions))
	for _, sess := range sessions {
		if exclude(sess.ChatID) || exclude(sess.SenderID) {
			continue
		}
		out = append(out, sess)
	}
	return out
}

func filterRulesExcluding(ruleList []model.Rule, exclude func(string) bool) []model.Rule {
	if exclude == nil {
		return ruleList
	}
	out := make([]model.Rule, 0, len(ruleList))
	for _, r := range ruleList {
		if exclude(r.ContactID) {
			continue
		}
		out = append(out, r)
	}
	return out
}

func buildExportContacts(sessions []api.SessionDTO) []exportContactSummary {
	byID := make(map[string]exportContactSummary)
	add := func(id, title string, isGroup bool) {
		if id == "" {
			return
		}
		if cur, ok := byID[id]; ok {
			if cur.Title == "" && title != "" {
				cur.Title = title
				byID[id] = cur
			}
			return
		}
		byID[id] = exportContactSummary{
			ID:      id,
			Title:   title,
			IsGroup: isGroup,
		}
	}
	for _, sess := range sessions {
		chatTitle := sess.ChatTitle
		if chatTitle == "" {
			chatTitle = sess.ChatName
		}
		senderTitle := sess.SenderTitle
		if senderTitle == "" {
			senderTitle = sess.SenderName
		}
		add(sess.ChatID, chatTitle, sess.IsGroup)
		add(sess.SenderID, senderTitle, false)
	}
	out := make([]exportContactSummary, 0, len(byID))
	for _, c := range byID {
		out = append(out, c)
	}
	slices.SortFunc(out, func(a, b exportContactSummary) int {
		return strings.Compare(a.ID, b.ID)
	})
	return out
}

func (s *Service) loadAllSessions(ctx context.Context) ([]api.SessionDTO, error) {
	all := make([]api.SessionDTO, 0)
	var before time.Time
	var beforeID string
	for {
		rows, nextBefore, err := s.store.ListSessions(ctx, store.ListQuery{
			Before:   before,
			BeforeID: beforeID,
			Limit:    200,
		})
		if err != nil {
			return nil, fmt.Errorf("service: export sessions: %w", err)
		}
		for _, r := range rows {
			all = append(all, api.ToSessionDTO(r))
		}
		if nextBefore == nil || len(rows) == 0 {
			break
		}
		before = *nextBefore
		beforeID = rows[len(rows)-1].ID
	}
	return all, nil
}

func encodeSessionsCSV(sessions []api.SessionDTO) ([]byte, error) {
	var buf bytes.Buffer
	w := csv.NewWriter(&buf)
	header := []string{
		"id", "chatId", "senderId", "isGroup", "chatName", "senderName",
		"media", "state", "reason", "startedAt", "lastSignalAt",
		"pausedAt", "endedAt", "signals", "typedMs", "notified",
	}
	if err := w.Write(header); err != nil {
		return nil, err
	}
	for _, s := range sessions {
		paused := ""
		if s.PausedAt != nil {
			paused = strconv.FormatInt(*s.PausedAt, 10)
		}
		ended := ""
		if s.EndedAt != nil {
			ended = strconv.FormatInt(*s.EndedAt, 10)
		}
		row := []string{
			csvSafe(s.ID),
			csvSafe(s.ChatID),
			csvSafe(s.SenderID),
			strconv.FormatBool(s.IsGroup),
			csvSafe(s.ChatName),
			csvSafe(s.SenderName),
			csvSafe(s.Media),
			csvSafe(s.State),
			csvSafe(s.Reason),
			strconv.FormatInt(s.StartedAt, 10),
			strconv.FormatInt(s.LastSignalAt, 10),
			paused,
			ended,
			strconv.Itoa(s.Signals),
			strconv.FormatInt(s.TypedMs, 10),
			strconv.FormatBool(s.Notified),
		}
		if err := w.Write(row); err != nil {
			return nil, err
		}
	}
	w.Flush()
	if err := w.Error(); err != nil {
		return nil, err
	}
	return buf.Bytes(), nil
}

// csvSafe neutralizes spreadsheet formula injection by prefixing cells that
// start with =, +, -, @, tab or CR with a single quote.
func csvSafe(v string) string {
	if v == "" {
		return v
	}
	switch v[0] {
	case '=', '+', '-', '@', '\t', '\r':
		return "'" + v
	}
	return v
}
