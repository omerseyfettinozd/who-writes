// Package rules implements notification mode resolution, quiet hours, VIP
// bypass, and per-sender sliding-window rate limiting (docs/ARCHITECTURE.md §6).
package rules

import (
	"slices"
	"sync"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// Phase distinguishes which notification decision is being evaluated.
type Phase int

const (
	// PhaseTyping evaluates whether to show a live "is typing" notification.
	PhaseTyping Phase = iota
	// PhaseGhost evaluates whether to show a "typed but didn't send" notification
	// when a session ends as abandoned.
	PhaseGhost
)

const (
	SuppressPaused        = "paused"
	SuppressQuietHours    = "quiet_hours"
	SuppressRateLimit     = "rate_limit"
	SuppressAudioDisabled = "audio_disabled"
)

type participantKey struct {
	groupID   string
	contactID string
}

// Resolver resolves effective notification/recording decisions from indexed
// rules and user settings. It is safe for concurrent use.
type Resolver struct {
	mu            sync.RWMutex
	byParticipant map[participantKey]model.Rule
	byGroup       map[string]model.Rule
	byContact     map[string]model.Rule
}

// NewResolver returns an empty Resolver.
func NewResolver() *Resolver {
	return &Resolver{
		byParticipant: make(map[participantKey]model.Rule),
		byGroup:       make(map[string]model.Rule),
		byContact:     make(map[string]model.Rule),
	}
}

// SetRules replaces the resolver's rule set atomically and rebuilds the
// participant, group, and contact lookup indexes.
func (r *Resolver) SetRules(rs []model.Rule) {
	byParticipant := make(map[participantKey]model.Rule)
	byGroup := make(map[string]model.Rule)
	byContact := make(map[string]model.Rule)

	for _, rule := range rs {
		switch {
		case rule.GroupID != "" && rule.ContactID != "":
			byParticipant[participantKey{groupID: rule.GroupID, contactID: rule.ContactID}] = rule
		case rule.GroupID != "":
			byGroup[rule.GroupID] = rule
		case rule.ContactID != "":
			byContact[rule.ContactID] = rule
		}
	}

	r.mu.Lock()
	r.byParticipant = byParticipant
	r.byGroup = byGroup
	r.byContact = byContact
	r.mu.Unlock()
}

// Decide evaluates recording and notification permissions for id, media, and
// phase at wall-clock time now (in now's own time.Location) under settings s.
// Decide does not consume rate-limit quota; callers check RateLimiter.Allow
// only when actually showing a new notification.
func (r *Resolver) Decide(id model.Identity, media string, phase Phase, now time.Time, s model.Settings) model.Decision {
	mode, vip := r.resolveModeAndVIP(id, s)

	var (
		record     bool
		wantTyping bool
		wantGhost  bool
	)

	switch mode {
	case model.ModeAll:
		record = true
		wantTyping = true
		wantGhost = true
	case model.ModeGhost:
		record = true
		wantGhost = true
	case model.ModeLog:
		record = true
	case model.ModeOff:
		record = false
	default:
		record = true
	}

	dec := model.Decision{
		Record: record,
		Mode:   mode,
		VIP:    vip,
	}

	wantNotify := false
	switch phase {
	case PhaseTyping:
		wantNotify = wantTyping
	case PhaseGhost:
		wantNotify = wantGhost
	}

	if !wantNotify {
		return dec
	}

	if s.PausedUntil > 0 && s.PausedUntil > now.UnixMilli() {
		dec.SuppressedBy = SuppressPaused
		return dec
	}

	if !s.NotifyAudio && (media == model.MediaAudio || media == model.MediaMixed) {
		dec.SuppressedBy = SuppressAudioDisabled
		return dec
	}

	if s.QuietHours.Enabled && !vip && inQuietHours(now, s.QuietHours) {
		dec.SuppressedBy = SuppressQuietHours
		return dec
	}

	switch phase {
	case PhaseTyping:
		dec.NotifyTyping = true
	case PhaseGhost:
		dec.NotifyGhost = true
	}
	return dec
}

func (r *Resolver) resolveModeAndVIP(id model.Identity, s model.Settings) (mode string, vip bool) {
	contactID := id.SenderID
	if contactID == "" && !id.IsGroup {
		contactID = id.ChatID
	}

	r.mu.RLock()
	defer r.mu.RUnlock()

	contactRule, hasContact := r.byContact[contactID]

	if !id.IsGroup {
		if hasContact {
			mode = contactRule.Mode
			vip = contactRule.VIP
		}
		if mode == "" {
			mode = defaultMode(s.DefaultDmMode, model.ModeAll)
		}
		return mode, vip
	}

	// Group priority: participant > group > contact (if ContactRulesApplyInGroups) > default.
	if pr, ok := r.byParticipant[participantKey{groupID: id.ChatID, contactID: contactID}]; ok {
		mode = pr.Mode
		vip = pr.VIP
	}
	if mode == "" {
		if gr, ok := r.byGroup[id.ChatID]; ok {
			mode = gr.Mode
			if !vip {
				vip = gr.VIP
			}
		}
	}
	if mode == "" && s.ContactRulesApplyInGroups && hasContact {
		mode = contactRule.Mode
	}
	if !vip && hasContact && contactRule.VIP {
		vip = true
	}
	if mode == "" {
		mode = defaultMode(s.DefaultGroupMode, model.ModeGhost)
	}
	return mode, vip
}

func defaultMode(configured, fallback string) string {
	if configured != "" {
		return configured
	}
	return fallback
}

func inQuietHours(now time.Time, qh model.QuietHours) bool {
	if !qh.Enabled || len(qh.Days) == 0 {
		return false
	}
	startMin, ok := parseHHMM(qh.Start)
	if !ok {
		return false
	}
	endMin, ok := parseHHMM(qh.End)
	if !ok {
		return false
	}
	if startMin == endMin {
		return false
	}

	// Use now's own Location directly (never convert to time.Local).
	nowMin := now.Hour()*60 + now.Minute()
	today := isoWeekday(now.Weekday())

	if startMin < endMin {
		// Same-day window: [startMin, endMin) starting on today.
		return nowMin >= startMin && nowMin < endMin && slices.Contains(qh.Days, today)
	}

	// Overnight window crossing midnight: [startMin, 24:00) on start day,
	// and [00:00, endMin) belonging to the window that started on prevDay.
	if nowMin >= startMin {
		return slices.Contains(qh.Days, today)
	}
	if nowMin < endMin {
		prevDay := today - 1
		if prevDay == 0 {
			prevDay = 7
		}
		return slices.Contains(qh.Days, prevDay)
	}
	return false
}

func isoWeekday(wd time.Weekday) int {
	if wd == time.Sunday {
		return 7
	}
	return int(wd)
}

func parseHHMM(s string) (int, bool) {
	if len(s) != 5 || s[2] != ':' {
		return 0, false
	}
	h1, h2 := s[0]-'0', s[1]-'0'
	m1, m2 := s[3]-'0', s[4]-'0'
	if h1 > 9 || h2 > 9 || m1 > 9 || m2 > 9 {
		return 0, false
	}
	h := int(h1)*10 + int(h2)
	m := int(m1)*10 + int(m2)
	if h == 24 && m == 0 {
		return 24 * 60, true
	}
	if h > 23 || m > 59 {
		return 0, false
	}
	return h*60 + m, true
}
