package store

import (
	"context"
	"fmt"
	"slices"
	"strings"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// ChatsQuery filters the v2.1 chats.list view.
type ChatsQuery struct {
	Kind       string // contact|group (required)
	ActiveOnly bool   // only chats with at least one session
	Query      string // Turkish-folded match on title/pushName/savedName/phone
	Limit      int    // <=0 -> no limit (the API layer applies defaults)
	Offset     int
	// ExcludeIDs are identities that never appear (own account, PN and/or LID).
	ExcludeIDs []string
	// ID restricts the result to one chat (used by groups.pulse).
	ID string
}

type chatAgg struct {
	id                        string
	total, ghost, sent, audio int
	lastAt, lastTypedMs       int64
	lastState, lastSenderID   string
}

type chatContact struct {
	id, lid, name, pushName string
	memberCount             int
}

// ListChats returns chat summaries (people or groups) sorted by last activity
// (newest first, never-active chats by folded title) and the total number of
// matches before pagination. Sessions are aggregated in a single GROUP BY /
// window query, never per row.
func (s *Store) ListChats(ctx context.Context, q ChatsQuery) ([]model.ChatSummary, int, error) {
	isGroup := false
	switch q.Kind {
	case "contact":
	case "group":
		isGroup = true
	default:
		return nil, 0, fmt.Errorf("%w: unknown chat kind %q", ErrInvalidInput, q.Kind)
	}

	excluded, err := s.ExpandIdentities(ctx, q.ExcludeIDs)
	if err != nil {
		return nil, 0, err
	}
	aggs, err := s.chatAggregates(ctx, isGroup, q.ID)
	if err != nil {
		return nil, 0, err
	}
	contacts, err := s.chatContacts(ctx, isGroup, q.ID)
	if err != nil {
		return nil, 0, err
	}
	rulesByID, err := s.chatRulesByID(ctx, isGroup)
	if err != nil {
		return nil, 0, err
	}

	// Candidate set.
	ids := make(map[string]struct{}, len(aggs)+len(contacts))
	for id := range aggs {
		ids[id] = struct{}{}
	}
	if !q.ActiveOnly {
		for id, c := range contacts {
			if isGroup || strings.TrimSpace(c.name) != "" || model.CleanPushName(c.pushName) != "" {
				ids[id] = struct{}{}
			}
		}
	}

	type entry struct {
		sum      model.ChatSummary
		sortKey  string
		lastSend string
	}
	entries := make([]entry, 0, len(ids))
	for id := range ids {
		if _, skip := excluded[id]; skip {
			continue
		}
		var aggPtr *chatAgg
		if a, ok := aggs[id]; ok {
			aggPtr = &a
		}
		var rulePtr *model.Rule
		if r, ok := rulesByID[id]; ok {
			rulePtr = &r
		}
		sum, lastSender := buildChatSummary(id, isGroup, contacts[id], aggPtr, rulePtr)
		if q.Query != "" && !chatMatches(q.Query, sum) {
			continue
		}
		entries = append(entries, entry{sum: sum, sortKey: foldSearch(sum.Title), lastSend: lastSender})
	}

	slices.SortFunc(entries, func(a, b entry) int {
		var la, lb int64
		if a.sum.LastActivityAt != nil {
			la = *a.sum.LastActivityAt
		}
		if b.sum.LastActivityAt != nil {
			lb = *b.sum.LastActivityAt
		}
		switch {
		case la != lb:
			if la > lb {
				return -1
			}
			return 1
		}
		if c := strings.Compare(a.sortKey, b.sortKey); c != 0 {
			return c
		}
		return strings.Compare(a.sum.ID, b.sum.ID)
	})

	total := len(entries)
	offset := max(q.Offset, 0)
	if offset > total {
		offset = total
	}
	end := total
	if q.Limit > 0 && offset+q.Limit < end {
		end = offset + q.Limit
	}
	page := entries[offset:end]

	// Titles of the last typing sender (groups only), looked up for the page.
	if isGroup {
		senderIDs := make([]string, 0, len(page))
		for _, e := range page {
			if e.lastSend != "" {
				senderIDs = append(senderIDs, e.lastSend)
			}
		}
		senders, err := s.lookupContacts(ctx, senderIDs)
		if err != nil {
			return nil, 0, err
		}
		for i := range page {
			if id := page[i].lastSend; id != "" {
				c := senders[id]
				page[i].sum.LastSenderTitle = model.Describe(id, false, c.name, c.pushName, 0).Title
			}
		}
	}

	out := make([]model.ChatSummary, len(page))
	for i, e := range page {
		out[i] = e.sum
	}
	return out, total, nil
}

// IsValidChatID reports whether id is a valid WhatsApp person PN, LID, or group JID.
func IsValidChatID(id string) bool {
	if id == "" || strings.TrimSpace(id) != id || strings.ContainsAny(id, " \t\r\n") {
		return false
	}
	user, server, ok := strings.Cut(id, "@")
	if !ok || user == "" || strings.Contains(server, "@") {
		return false
	}
	if strings.HasPrefix(user, ":") {
		return false
	}
	switch server {
	case "s.whatsapp.net", "c.us", "lid", "hosted.lid", "g.us":
		return true
	default:
		return false
	}
}

// GetChat returns the ChatSummary for a single person PN JID, LID, or group JID.
// When the chat has no sessions or contact row, it returns a summary built via
// model.Describe with zero counts. Unlike ListChats, it does not exclude any identity.
func (s *Store) GetChat(ctx context.Context, id string) (model.ChatSummary, error) {
	if !IsValidChatID(id) {
		return model.ChatSummary{}, fmt.Errorf("%w: invalid chat id %q", ErrInvalidInput, id)
	}
	isGroup := model.IsGroupID(id)

	aggs, err := s.chatAggregates(ctx, isGroup, id)
	if err != nil {
		return model.ChatSummary{}, err
	}
	contacts, err := s.chatContacts(ctx, isGroup, id)
	if err != nil {
		return model.ChatSummary{}, err
	}
	rulesByID, err := s.chatRulesByID(ctx, isGroup)
	if err != nil {
		return model.ChatSummary{}, err
	}

	var aggPtr *chatAgg
	if a, ok := aggs[id]; ok {
		aggPtr = &a
	}
	var rulePtr *model.Rule
	if r, ok := rulesByID[id]; ok {
		rulePtr = &r
	}
	sum, lastSender := buildChatSummary(id, isGroup, contacts[id], aggPtr, rulePtr)
	if isGroup && lastSender != "" {
		senders, err := s.lookupContacts(ctx, []string{lastSender})
		if err != nil {
			return model.ChatSummary{}, err
		}
		sc := senders[lastSender]
		sum.LastSenderTitle = model.Describe(lastSender, false, sc.name, sc.pushName, 0).Title
	}
	return sum, nil
}

func (s *Store) chatRulesByID(ctx context.Context, isGroup bool) (map[string]model.Rule, error) {
	ruleList, err := s.ListRules(ctx)
	if err != nil {
		return nil, err
	}
	rulesByID := make(map[string]model.Rule)
	for _, r := range ruleList {
		switch {
		case isGroup && r.GroupID != "" && r.ContactID == "":
			rulesByID[r.GroupID] = r
		case !isGroup && r.GroupID == "" && r.ContactID != "":
			rulesByID[r.ContactID] = r
		}
	}
	return rulesByID, nil
}

func buildChatSummary(id string, isGroup bool, c chatContact, a *chatAgg, r *model.Rule) (model.ChatSummary, string) {
	d := model.Describe(id, isGroup, c.name, c.pushName, c.memberCount)
	sum := model.ChatSummary{
		ID:          id,
		IsGroup:     isGroup,
		Title:       d.Title,
		Subtitle:    d.Subtitle,
		IsSaved:     d.IsSaved,
		PushName:    model.CleanPushName(c.pushName),
		Phone:       model.PhoneDigits(id),
		MemberCount: c.memberCount,
	}
	if d.IsSaved {
		sum.SavedName = strings.TrimSpace(c.name)
	}
	if r != nil {
		sum.Mode, sum.VIP = r.Mode, r.VIP
	}
	var lastSender string
	if a != nil {
		sum.Total, sum.Ghost, sum.Sent, sum.Audio = a.total, a.ghost, a.sent, a.audio
		at, typed := a.lastAt, a.lastTypedMs
		sum.LastActivityAt, sum.LastTypedMs = &at, &typed
		sum.LastState = a.lastState
		lastSender = a.lastSenderID
	}
	return sum, lastSender
}

func chatMatches(query string, c model.ChatSummary) bool {
	nq := foldSearch(query)
	if nq == "" {
		return true
	}
	hay := foldSearch(strings.Join([]string{c.Title, c.SavedName, c.PushName, formatPhone(c.ID), c.Phone}, " "))
	if strings.Contains(hay, nq) {
		return true
	}
	// Digits-only query ("0532 123", "+90 532"): compare against phone digits.
	var digits strings.Builder
	for _, r := range query {
		switch {
		case r >= '0' && r <= '9':
			digits.WriteRune(r)
		case r == ' ' || r == '+' || r == '-' || r == '(' || r == ')':
		default:
			return false
		}
	}
	d := digits.String()
	return d != "" && c.Phone != "" && strings.Contains(c.Phone, d)
}

func (s *Store) chatAggregates(ctx context.Context, isGroup bool, onlyID string) (map[string]chatAgg, error) {
	key, cond := "sender_id", "is_group = 0" // Kişiler: yalnız birebir (DM) oturumlar
	if isGroup {
		key, cond = "chat_id", "is_group = 1"
	}
	args := []any{model.SessionAbandoned, model.SessionSent, model.MediaAudio, model.MediaMixed}
	if onlyID != "" {
		cond += " AND " + key + " = ?"
		args = append(args, onlyID)
	}
	rows, err := s.db.QueryContext(ctx, `
		SELECT k, state, typed_ms, sender_id, started_at, total, ghost, sent, audio FROM (
			SELECT `+key+` AS k, state, typed_ms, sender_id, started_at,
				ROW_NUMBER() OVER (PARTITION BY `+key+` ORDER BY started_at DESC, id DESC) AS rn,
				COUNT(*) OVER (PARTITION BY `+key+`) AS total,
				SUM(CASE WHEN state = ? THEN 1 ELSE 0 END) OVER (PARTITION BY `+key+`) AS ghost,
				SUM(CASE WHEN state = ? THEN 1 ELSE 0 END) OVER (PARTITION BY `+key+`) AS sent,
				SUM(CASE WHEN media IN (?, ?) THEN 1 ELSE 0 END) OVER (PARTITION BY `+key+`) AS audio
			FROM sessions WHERE `+cond+`
		) WHERE rn = 1`, args...)
	if err != nil {
		return nil, fmt.Errorf("store: chat aggregates: %w", err)
	}
	defer rows.Close()
	out := make(map[string]chatAgg)
	for rows.Next() {
		var a chatAgg
		if err := rows.Scan(&a.id, &a.lastState, &a.lastTypedMs, &a.lastSenderID, &a.lastAt, &a.total, &a.ghost, &a.sent, &a.audio); err != nil {
			return nil, fmt.Errorf("store: scan chat aggregate: %w", err)
		}
		out[a.id] = a
	}
	if err := rows.Err(); err != nil {
		return nil, fmt.Errorf("store: iterate chat aggregates: %w", err)
	}
	return out, nil
}

func (s *Store) chatContacts(ctx context.Context, isGroup bool, onlyID string) (map[string]chatContact, error) {
	q := `SELECT jid, COALESCE(lid, ''), COALESCE(name, ''), COALESCE(push_name, ''), member_count FROM contacts WHERE is_group = ?`
	args := []any{boolToInt(isGroup)}
	if onlyID != "" {
		q += " AND jid = ?"
		args = append(args, onlyID)
	}
	rows, err := s.db.QueryContext(ctx, q, args...)
	if err != nil {
		return nil, fmt.Errorf("store: chat contacts: %w", err)
	}
	defer rows.Close()
	out := make(map[string]chatContact)
	for rows.Next() {
		var c chatContact
		if err := rows.Scan(&c.id, &c.lid, &c.name, &c.pushName, &c.memberCount); err != nil {
			return nil, fmt.Errorf("store: scan chat contact: %w", err)
		}
		out[c.id] = c
	}
	return out, rows.Err()
}

// lookupContacts fetches contact rows for ids (missing ids are absent).
func (s *Store) lookupContacts(ctx context.Context, ids []string) (map[string]chatContact, error) {
	out := make(map[string]chatContact, len(ids))
	const chunk = 400
	for start := 0; start < len(ids); start += chunk {
		part := ids[start:min(start+chunk, len(ids))]
		ph := strings.TrimSuffix(strings.Repeat("?,", len(part)), ",")
		args := make([]any, len(part))
		for i, id := range part {
			args[i] = id
		}
		rows, err := s.db.QueryContext(ctx, `SELECT jid, COALESCE(lid, ''), COALESCE(name, ''), COALESCE(push_name, ''), member_count FROM contacts WHERE jid IN (`+ph+`)`, args...)
		if err != nil {
			return nil, fmt.Errorf("store: lookup contacts: %w", err)
		}
		for rows.Next() {
			var c chatContact
			if err := rows.Scan(&c.id, &c.lid, &c.name, &c.pushName, &c.memberCount); err != nil {
				rows.Close()
				return nil, fmt.Errorf("store: scan contact: %w", err)
			}
			out[c.id] = c
		}
		if err := rows.Err(); err != nil {
			rows.Close()
			return nil, err
		}
		rows.Close()
	}
	return out, nil
}

// ExpandIdentities returns ids plus every known alias (PN <-> LID through the
// contacts table and the lid_mappings cache) as a set.
func (s *Store) ExpandIdentities(ctx context.Context, ids []string) (map[string]struct{}, error) {
	set := make(map[string]struct{}, len(ids)*2)
	for _, id := range ids {
		if strings.TrimSpace(id) != "" {
			set[id] = struct{}{}
		}
	}
	if len(set) == 0 {
		return set, nil
	}
	base := make([]any, 0, len(set))
	for id := range set {
		base = append(base, id)
	}
	ph := strings.TrimSuffix(strings.Repeat("?,", len(base)), ",")
	queries := []string{
		`SELECT lid FROM contacts WHERE jid IN (` + ph + `) AND COALESCE(lid, '') != ''`,
		`SELECT jid FROM contacts WHERE lid IN (` + ph + `)`,
		`SELECT lid FROM lid_mappings WHERE pn IN (` + ph + `)`,
		`SELECT pn FROM lid_mappings WHERE lid IN (` + ph + `)`,
	}
	for _, q := range queries {
		rows, err := s.db.QueryContext(ctx, q, base...)
		if err != nil {
			return nil, fmt.Errorf("store: expand identities: %w", err)
		}
		for rows.Next() {
			var v string
			if err := rows.Scan(&v); err != nil {
				rows.Close()
				return nil, fmt.Errorf("store: scan identity: %w", err)
			}
			set[v] = struct{}{}
		}
		if err := rows.Err(); err != nil {
			rows.Close()
			return nil, err
		}
		rows.Close()
	}
	return set, nil
}

// GroupPulseData is the store-side payload of groups.pulse.
type GroupPulseData struct {
	Group   model.ChatSummary
	Live    []SessionRow
	Leaders []model.MemberStat
	Members []model.MemberStat
	Heatmap [7][24]int
	Busiest *model.Busiest
}

// GroupPulse aggregates one group's activity. extra lists additional known
// participants (e.g. from WhatsApp) that are appended with zero activity when
// they have no sessions. excludeIDs (own account) never appear as members.
func (s *Store) GroupPulse(ctx context.Context, groupID string, loc *time.Location, extra []model.Contact, excludeIDs []string) (GroupPulseData, error) {
	if strings.TrimSpace(groupID) == "" {
		return GroupPulseData{}, fmt.Errorf("%w: group id is required", ErrInvalidInput)
	}
	if loc == nil {
		loc = time.UTC
	}
	var out GroupPulseData

	groups, _, err := s.ListChats(ctx, ChatsQuery{Kind: "group", ID: groupID})
	if err != nil {
		return out, err
	}
	if len(groups) > 0 {
		out.Group = groups[0]
	} else {
		d := model.Describe(groupID, true, "", "", 0)
		out.Group = model.ChatSummary{ID: groupID, IsGroup: true, Title: d.Title, Subtitle: d.Subtitle}
	}

	live, _, err := s.ListSessions(ctx, ListQuery{Filter: "live", ChatID: groupID, Limit: 200})
	if err != nil {
		return out, err
	}
	out.Live = live

	excluded, err := s.ExpandIdentities(ctx, excludeIDs)
	if err != nil {
		return out, err
	}

	// Participant rules.
	ruleRows, err := s.db.QueryContext(ctx, `SELECT contact_id, mode FROM rules WHERE group_id = ? AND contact_id != ''`, groupID)
	if err != nil {
		return out, fmt.Errorf("store: pulse rules: %w", err)
	}
	modes := make(map[string]string)
	for ruleRows.Next() {
		var id, mode string
		if err := ruleRows.Scan(&id, &mode); err != nil {
			ruleRows.Close()
			return out, fmt.Errorf("store: scan pulse rule: %w", err)
		}
		modes[id] = mode
	}
	if err := ruleRows.Err(); err != nil {
		ruleRows.Close()
		return out, err
	}
	ruleRows.Close()

	// Members with activity.
	memRows, err := s.db.QueryContext(ctx, `
		SELECT s.sender_id, COUNT(*),
			SUM(CASE WHEN s.state = ? THEN 1 ELSE 0 END),
			SUM(CASE WHEN s.state = ? THEN 1 ELSE 0 END),
			SUM(CASE WHEN s.media IN (?, ?) THEN 1 ELSE 0 END),
			MAX(s.started_at),
			COALESCE(c.name, ''), COALESCE(c.push_name, '')
		FROM sessions s LEFT JOIN contacts c ON c.jid = s.sender_id
		WHERE s.chat_id = ?
		GROUP BY s.sender_id`,
		model.SessionAbandoned, model.SessionSent, model.MediaAudio, model.MediaMixed, groupID)
	if err != nil {
		return out, fmt.Errorf("store: pulse members: %w", err)
	}
	seen := make(map[string]struct{})
	var active []model.MemberStat
	for memRows.Next() {
		var (
			m          model.MemberStat
			last       int64
			name, push string
		)
		if err := memRows.Scan(&m.ID, &m.Total, &m.Ghost, &m.Sent, &m.Audio, &last, &name, &push); err != nil {
			memRows.Close()
			return out, fmt.Errorf("store: scan pulse member: %w", err)
		}
		if _, skip := excluded[m.ID]; skip {
			continue
		}
		d := model.Describe(m.ID, false, name, push, 0)
		m.Title, m.Subtitle, m.IsSaved = d.Title, d.Subtitle, d.IsSaved
		m.LastActivityAt = &last
		m.Mode = modes[m.ID]
		seen[m.ID] = struct{}{}
		active = append(active, m)
	}
	if err := memRows.Err(); err != nil {
		memRows.Close()
		return out, err
	}
	memRows.Close()

	slices.SortFunc(active, func(a, b model.MemberStat) int {
		if a.Total != b.Total {
			return b.Total - a.Total
		}
		if c := strings.Compare(foldSearch(a.Title), foldSearch(b.Title)); c != 0 {
			return c
		}
		return strings.Compare(a.ID, b.ID)
	})

	// Leaders: top 5 by ghosts (> 0).
	leaders := slices.Clone(active)
	slices.SortStableFunc(leaders, func(a, b model.MemberStat) int { return b.Ghost - a.Ghost })
	for _, m := range leaders {
		if m.Ghost > 0 && len(out.Leaders) < 5 {
			out.Leaders = append(out.Leaders, m)
		}
	}

	// Other known participants (zero activity), alphabetical.
	var others []model.MemberStat
	if len(extra) > 0 {
		extraIDs := make([]string, 0, len(extra))
		for _, p := range extra {
			extraIDs = append(extraIDs, p.ID)
		}
		stored, err := s.lookupContacts(ctx, extraIDs)
		if err != nil {
			return out, err
		}
		for _, p := range extra {
			if _, dup := seen[p.ID]; dup || p.ID == "" || p.IsGroup {
				continue
			}
			if _, skip := excluded[p.ID]; skip {
				continue
			}
			seen[p.ID] = struct{}{}
			st := stored[p.ID]
			name, push := p.Name, p.PushName
			if strings.TrimSpace(name) == "" {
				name = st.name
			}
			if model.CleanPushName(push) == "" {
				push = st.pushName
			}
			d := model.Describe(p.ID, false, name, push, 0)
			others = append(others, model.MemberStat{
				ID: p.ID, Title: d.Title, Subtitle: d.Subtitle, IsSaved: d.IsSaved, Mode: modes[p.ID],
			})
		}
		slices.SortFunc(others, func(a, b model.MemberStat) int {
			if c := strings.Compare(foldSearch(a.Title), foldSearch(b.Title)); c != 0 {
				return c
			}
			return strings.Compare(a.ID, b.ID)
		})
	}
	out.Members = append(append([]model.MemberStat{}, active...), others...)

	// Heatmap (0 = Monday) in loc, busiest cell.
	hmRows, err := s.db.QueryContext(ctx, `SELECT started_at FROM sessions WHERE chat_id = ?`, groupID)
	if err != nil {
		return out, fmt.Errorf("store: pulse heatmap: %w", err)
	}
	defer hmRows.Close()
	for hmRows.Next() {
		var ms int64
		if err := hmRows.Scan(&ms); err != nil {
			return out, fmt.Errorf("store: scan pulse heatmap: %w", err)
		}
		t := time.UnixMilli(ms).In(loc)
		out.Heatmap[(int(t.Weekday())+6)%7][t.Hour()]++
	}
	if err := hmRows.Err(); err != nil {
		return out, err
	}
	best := 0
	for d := range out.Heatmap {
		for h, n := range out.Heatmap[d] {
			if n > best {
				best = n
				out.Busiest = &model.Busiest{Day: d, Hour: h}
			}
		}
	}
	return out, nil
}
