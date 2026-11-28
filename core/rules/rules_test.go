package rules_test

import (
	"sync"
	"testing"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/rules"
)

var (
	dmAlice   = model.Identity{ChatID: "alice@s.whatsapp.net", SenderID: "alice@s.whatsapp.net"}
	grpFamily = model.Identity{ChatID: "family@g.us", SenderID: "alice@s.whatsapp.net", IsGroup: true}
	daytime   = time.Date(2026, 11, 25, 14, 0, 0, 0, time.UTC) // Wednesday 14:00 UTC
)

func TestPriorityAndDefaults(t *testing.T) {
	tests := []struct {
		name             string
		id               model.Identity
		phase            rules.Phase
		contactInGroups  bool
		defaultDM        string
		defaultGroup     string
		ruleList         []model.Rule
		wantMode         string
		wantRecord       bool
		wantNotifyTyping bool
		wantNotifyGhost  bool
		wantVIP          bool
		wantSuppressedBy string
	}{
		{
			name:             "dm_uses_default_all",
			id:               dmAlice,
			phase:            rules.PhaseTyping,
			wantMode:         model.ModeAll,
			wantRecord:       true,
			wantNotifyTyping: true,
		},
		{
			name:            "group_uses_default_ghost_phase_typing",
			id:              grpFamily,
			phase:           rules.PhaseTyping,
			wantMode:        model.ModeGhost,
			wantRecord:      true,
			wantNotifyGhost: false,
		},
		{
			name:            "group_uses_default_ghost_phase_ghost",
			id:              grpFamily,
			phase:           rules.PhaseGhost,
			wantMode:        model.ModeGhost,
			wantRecord:      true,
			wantNotifyGhost: true,
		},
		{
			name:         "custom_defaults",
			id:           dmAlice,
			phase:        rules.PhaseGhost,
			defaultDM:    model.ModeLog,
			defaultGroup: model.ModeOff,
			wantMode:     model.ModeLog,
			wantRecord:   true,
		},
		{
			name:  "dm_contact_rule_overrides_default",
			id:    dmAlice,
			phase: rules.PhaseTyping,
			ruleList: []model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeOff},
			},
			wantMode:   model.ModeOff,
			wantRecord: false,
		},
		{
			name:            "group_ignores_contact_rule_when_setting_false",
			id:              grpFamily,
			phase:           rules.PhaseTyping,
			contactInGroups: false,
			ruleList: []model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeAll},
			},
			wantMode:         model.ModeGhost,
			wantRecord:       true,
			wantNotifyTyping: false,
		},
		{
			name:            "group_applies_contact_rule_when_setting_true",
			id:              grpFamily,
			phase:           rules.PhaseTyping,
			contactInGroups: true,
			ruleList: []model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeAll},
			},
			wantMode:         model.ModeAll,
			wantRecord:       true,
			wantNotifyTyping: true,
		},
		{
			name:            "group_rule_beats_contact_rule",
			id:              grpFamily,
			phase:           rules.PhaseGhost,
			contactInGroups: true,
			ruleList: []model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeAll},
				{GroupID: grpFamily.ChatID, Mode: model.ModeLog},
			},
			wantMode:        model.ModeLog,
			wantRecord:      true,
			wantNotifyGhost: false,
		},
		{
			name:            "participant_rule_beats_group_and_contact",
			id:              grpFamily,
			phase:           rules.PhaseTyping,
			contactInGroups: true,
			ruleList: []model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeOff},
				{GroupID: grpFamily.ChatID, Mode: model.ModeLog},
				{GroupID: grpFamily.ChatID, ContactID: dmAlice.SenderID, Mode: model.ModeAll, VIP: true},
			},
			wantMode:         model.ModeAll,
			wantRecord:       true,
			wantNotifyTyping: true,
			wantVIP:          true,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := rules.NewResolver()
			r.SetRules(tc.ruleList)

			s := model.DefaultSettings()
			s.ContactRulesApplyInGroups = tc.contactInGroups
			if tc.defaultDM != "" {
				s.DefaultDmMode = tc.defaultDM
			}
			if tc.defaultGroup != "" {
				s.DefaultGroupMode = tc.defaultGroup
			}

			got := r.Decide(tc.id, model.MediaText, tc.phase, daytime, s)
			if got.Mode != tc.wantMode ||
				got.Record != tc.wantRecord ||
				got.NotifyTyping != tc.wantNotifyTyping ||
				got.NotifyGhost != tc.wantNotifyGhost ||
				got.VIP != tc.wantVIP ||
				got.SuppressedBy != tc.wantSuppressedBy {
				t.Fatalf("Decide() = %+v, want mode=%s record=%v typing=%v ghost=%v vip=%v supp=%q",
					got, tc.wantMode, tc.wantRecord, tc.wantNotifyTyping, tc.wantNotifyGhost, tc.wantVIP, tc.wantSuppressedBy)
			}
		})
	}
}

func TestModesRecordAndNotify(t *testing.T) {
	modes := []struct {
		mode       string
		wantRec    bool
		wantTyping bool
		wantGhost  bool
	}{
		{model.ModeAll, true, true, true},
		{model.ModeGhost, true, false, true},
		{model.ModeLog, true, false, false},
		{model.ModeOff, false, false, false},
	}

	for _, tc := range modes {
		t.Run(tc.mode, func(t *testing.T) {
			r := rules.NewResolver()
			s := model.DefaultSettings()
			s.DefaultDmMode = tc.mode

			dt := r.Decide(dmAlice, model.MediaText, rules.PhaseTyping, daytime, s)
			dg := r.Decide(dmAlice, model.MediaText, rules.PhaseGhost, daytime, s)

			if dt.Record != tc.wantRec || dt.NotifyTyping != tc.wantTyping || dt.NotifyGhost {
				t.Fatalf("PhaseTyping(%s) = %+v, want rec=%v typing=%v ghost=false", tc.mode, dt, tc.wantRec, tc.wantTyping)
			}
			if dg.Record != tc.wantRec || dg.NotifyGhost != tc.wantGhost || dg.NotifyTyping {
				t.Fatalf("PhaseGhost(%s) = %+v, want rec=%v typing=false ghost=%v", tc.mode, dg, tc.wantRec, tc.wantGhost)
			}
		})
	}
}

func TestQuietHours(t *testing.T) {
	utcPlus3 := time.FixedZone("UTC+3", 3*3600)
	utcMinus5 := time.FixedZone("UTC-5", -5*3600)

	// Reference dates:
	// 2026-11-23 = Monday (1)
	// 2026-11-27 = Friday (5)
	// 2026-11-28 = Saturday (6)
	// 2026-11-29 = Sunday (7)
	// 2026-11-30 = Monday (1)
	tests := []struct {
		name           string
		qh             model.QuietHours
		now            time.Time
		vip            bool
		mode           string
		phase          rules.Phase
		wantNotify     bool
		wantSuppressed string
	}{
		{
			name:       "disabled",
			qh:         model.QuietHours{Enabled: false, Start: "00:00", End: "08:00", Days: []int{1, 2, 3, 4, 5, 6, 7}},
			now:        time.Date(2026, 11, 23, 3, 0, 0, 0, time.UTC),
			wantNotify: true,
		},
		{
			name:           "same_day_start_inclusive",
			qh:             model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:            time.Date(2026, 11, 23, 0, 0, 0, 0, time.UTC), // Mon 00:00
			wantSuppressed: "quiet_hours",
		},
		{
			name:       "same_day_end_exclusive",
			qh:         model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:        time.Date(2026, 11, 23, 8, 0, 0, 0, time.UTC), // Mon 08:00
			wantNotify: true,
		},
		{
			name:       "same_day_wrong_weekday",
			qh:         model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:        time.Date(2026, 11, 24, 3, 0, 0, 0, time.UTC), // Tue 03:00
			wantNotify: true,
		},
		{
			name:           "crosses_midnight_evening_part_on_start_day",
			qh:             model.QuietHours{Enabled: true, Start: "23:00", End: "07:00", Days: []int{5}}, // Friday night
			now:            time.Date(2026, 11, 27, 23, 30, 0, 0, time.UTC),                               // Fri 23:30
			wantSuppressed: "quiet_hours",
		},
		{
			name:           "crosses_midnight_morning_part_belongs_to_previous_day",
			qh:             model.QuietHours{Enabled: true, Start: "23:00", End: "07:00", Days: []int{5}}, // Friday night -> Sat morning
			now:            time.Date(2026, 11, 28, 6, 59, 0, 0, time.UTC),                                // Sat 06:59
			wantSuppressed: "quiet_hours",
		},
		{
			name:       "crosses_midnight_morning_part_end_exclusive",
			qh:         model.QuietHours{Enabled: true, Start: "23:00", End: "07:00", Days: []int{5}},
			now:        time.Date(2026, 11, 28, 7, 0, 0, 0, time.UTC), // Sat 07:00
			wantNotify: true,
		},
		{
			name:       "crosses_midnight_friday_early_morning_uses_thursday_not_friday",
			qh:         model.QuietHours{Enabled: true, Start: "23:00", End: "07:00", Days: []int{5}},
			now:        time.Date(2026, 11, 27, 2, 0, 0, 0, time.UTC), // Fri 02:00 (started Thu=4)
			wantNotify: true,
		},
		{
			name:           "crosses_midnight_sunday_to_monday_wraparound",
			qh:             model.QuietHours{Enabled: true, Start: "22:00", End: "06:00", Days: []int{7}}, // Sun -> Mon
			now:            time.Date(2026, 11, 30, 1, 30, 0, 0, time.UTC),                                // Mon 01:30
			wantSuppressed: "quiet_hours",
		},
		{
			name:           "uses_now_location_not_local_plus3",
			qh:             model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:            time.Date(2026, 11, 22, 22, 0, 0, 0, time.UTC).In(utcPlus3), // Mon 01:00 in UTC+3
			wantSuppressed: "quiet_hours",
		},
		{
			name:       "uses_now_location_not_local_minus5",
			qh:         model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:        time.Date(2026, 11, 23, 2, 0, 0, 0, time.UTC).In(utcMinus5), // Sun 21:00 in UTC-5
			wantNotify: true,
		},
		{
			name:       "vip_pierces_quiet_hours",
			qh:         model.QuietHours{Enabled: true, Start: "23:00", End: "07:00", Days: []int{5}},
			now:        time.Date(2026, 11, 28, 2, 0, 0, 0, time.UTC),
			vip:        true,
			wantNotify: true,
		},
		{
			name:           "mode_ghost_in_typing_phase_not_suppressed_by_quiet_hours",
			qh:             model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1}},
			now:            time.Date(2026, 11, 23, 3, 0, 0, 0, time.UTC),
			mode:           model.ModeGhost,
			phase:          rules.PhaseTyping,
			wantNotify:     false,
			wantSuppressed: "",
		},
		{
			name:       "equal_start_and_end_empty_window",
			qh:         model.QuietHours{Enabled: true, Start: "08:00", End: "08:00", Days: []int{1, 2, 3, 4, 5, 6, 7}},
			now:        time.Date(2026, 11, 23, 8, 0, 0, 0, time.UTC),
			wantNotify: true,
		},
		{
			name:       "empty_days_never_quiet",
			qh:         model.QuietHours{Enabled: true, Start: "00:00", End: "23:59", Days: nil},
			now:        time.Date(2026, 11, 23, 12, 0, 0, 0, time.UTC),
			wantNotify: true,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			r := rules.NewResolver()
			mode := tc.mode
			if mode == "" {
				mode = model.ModeAll
			}
			if tc.vip {
				r.SetRules([]model.Rule{{ContactID: dmAlice.SenderID, Mode: mode, VIP: true}})
			}
			s := model.DefaultSettings()
			s.DefaultDmMode = mode
			s.QuietHours = tc.qh

			got := r.Decide(dmAlice, model.MediaText, tc.phase, tc.now, s)
			if !got.Record {
				t.Fatalf("expected Record=true during quiet hours, got %+v", got)
			}
			gotNotify := got.NotifyTyping
			if tc.phase == rules.PhaseGhost {
				gotNotify = got.NotifyGhost
			}
			if gotNotify != tc.wantNotify || got.SuppressedBy != tc.wantSuppressed {
				t.Fatalf("Decide() = %+v, want notify=%v suppressedBy=%q", got, tc.wantNotify, tc.wantSuppressed)
			}
		})
	}
}

func TestVIPContactInGroupPiercesQuietHours(t *testing.T) {
	r := rules.NewResolver()
	r.SetRules([]model.Rule{
		{ContactID: grpFamily.SenderID, Mode: model.ModeAll, VIP: true},
	})
	s := model.DefaultSettings() // DefaultGroupMode = ghost, ContactRulesApplyInGroups = false
	s.QuietHours = model.QuietHours{Enabled: true, Start: "00:00", End: "08:00", Days: []int{1, 2, 3, 4, 5, 6, 7}}

	night := time.Date(2026, 11, 25, 3, 0, 0, 0, time.UTC)
	got := r.Decide(grpFamily, model.MediaText, rules.PhaseGhost, night, s)
	if !got.VIP || !got.NotifyGhost || got.SuppressedBy != "" {
		t.Fatalf("VIP contact in group should pierce quiet hours for ghost: %+v", got)
	}
}

func TestPauseSuppression(t *testing.T) {
	r := rules.NewResolver()
	r.SetRules([]model.Rule{{ContactID: dmAlice.SenderID, Mode: model.ModeAll, VIP: true}})

	nowMs := daytime.UnixMilli()
	tests := []struct {
		name           string
		pausedUntil    int64
		wantNotify     bool
		wantSuppressed string
	}{
		{name: "future_suppresses_even_vip", pausedUntil: nowMs + 1, wantNotify: false, wantSuppressed: "paused"},
		{name: "exact_now_not_paused", pausedUntil: nowMs, wantNotify: true, wantSuppressed: ""},
		{name: "past_not_paused", pausedUntil: nowMs - 1000, wantNotify: true, wantSuppressed: ""},
		{name: "zero_not_paused", pausedUntil: 0, wantNotify: true, wantSuppressed: ""},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			s := model.DefaultSettings()
			s.PausedUntil = tc.pausedUntil
			got := r.Decide(dmAlice, model.MediaText, rules.PhaseTyping, daytime, s)
			if !got.Record || got.NotifyTyping != tc.wantNotify || got.SuppressedBy != tc.wantSuppressed {
				t.Fatalf("Decide() = %+v, want record=true notify=%v supp=%q", got, tc.wantNotify, tc.wantSuppressed)
			}
		})
	}
}

func TestAudioSuppression(t *testing.T) {
	tests := []struct {
		name           string
		notifyAudio    bool
		media          string
		phase          rules.Phase
		wantNotify     bool
		wantSuppressed string
	}{
		{name: "audio_disabled_typing_audio", notifyAudio: false, media: model.MediaAudio, phase: rules.PhaseTyping, wantSuppressed: "audio_disabled"},
		{name: "audio_disabled_ghost_mixed", notifyAudio: false, media: model.MediaMixed, phase: rules.PhaseGhost, wantSuppressed: "audio_disabled"},
		{name: "audio_disabled_text_allowed", notifyAudio: false, media: model.MediaText, phase: rules.PhaseTyping, wantNotify: true},
		{name: "audio_enabled_audio_allowed", notifyAudio: true, media: model.MediaAudio, phase: rules.PhaseTyping, wantNotify: true},
		{name: "audio_enabled_mixed_allowed", notifyAudio: true, media: model.MediaMixed, phase: rules.PhaseGhost, wantNotify: true},
	}

	r := rules.NewResolver()
	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			s := model.DefaultSettings()
			s.NotifyAudio = tc.notifyAudio
			got := r.Decide(dmAlice, tc.media, tc.phase, daytime, s)
			if !got.Record {
				t.Fatalf("Record = false, want true")
			}
			gotNotify := got.NotifyTyping
			if tc.phase == rules.PhaseGhost {
				gotNotify = got.NotifyGhost
			}
			if gotNotify != tc.wantNotify || got.SuppressedBy != tc.wantSuppressed {
				t.Fatalf("Decide() = %+v, want notify=%v supp=%q", got, tc.wantNotify, tc.wantSuppressed)
			}
		})
	}
}

func TestResolverConcurrentRace(t *testing.T) {
	r := rules.NewResolver()
	s := model.DefaultSettings()

	var wg sync.WaitGroup
	wg.Add(1)
	go func() {
		defer wg.Done()
		for range 100 {
			r.SetRules([]model.Rule{
				{ContactID: dmAlice.SenderID, Mode: model.ModeGhost},
				{GroupID: grpFamily.ChatID, Mode: model.ModeAll},
			})
			r.SetRules(nil)
		}
	}()
	for range 4 {
		wg.Add(1)
		go func() {
			defer wg.Done()
			for range 100 {
				_ = r.Decide(dmAlice, model.MediaText, rules.PhaseTyping, daytime, s)
				_ = r.Decide(grpFamily, model.MediaAudio, rules.PhaseGhost, daytime, s)
			}
		}()
	}
	wg.Wait()
}

func TestRateLimiterSlidingWindow(t *testing.T) {
	l := rules.NewRateLimiter()
	t0 := daytime

	// Limit = 3 per 10-minute sliding window.
	if !l.Allow("alice", t0, 3) {
		t.Fatal("1st allow at t+0m should pass")
	}
	if !l.Allow("alice", t0.Add(2*time.Minute), 3) {
		t.Fatal("2nd allow at t+2m should pass")
	}
	if !l.Allow("alice", t0.Add(5*time.Minute), 3) {
		t.Fatal("3rd allow at t+5m should pass")
	}
	// 4th within 10 minutes is denied and must NOT count toward window.
	if l.Allow("alice", t0.Add(6*time.Minute), 3) {
		t.Fatal("4th allow at t+6m should be denied")
	}
	if l.Allow("alice", t0.Add(9*time.Minute+59*time.Second), 3) {
		t.Fatal("allow at t+9m59s should still be denied")
	}

	// Independent sender is unaffected.
	if !l.Allow("bob", t0.Add(6*time.Minute), 3) {
		t.Fatal("other sender should be allowed independently")
	}

	// At t+10m, the t+0m entry slides out; 1 slot frees up.
	if !l.Allow("alice", t0.Add(10*time.Minute), 3) {
		t.Fatal("allow at t+10m should pass after t+0m expires")
	}
	// Window now has [t+2m, t+5m, t+10m] -> next at t+11m denied.
	if l.Allow("alice", t0.Add(11*time.Minute), 3) {
		t.Fatal("allow at t+11m should be denied")
	}
	// At t+12m, t+2m expires -> passes.
	if !l.Allow("alice", t0.Add(12*time.Minute), 3) {
		t.Fatal("allow at t+12m should pass after t+2m expires")
	}
}

func TestRateLimiterUnlimitedAndConcurrent(t *testing.T) {
	l := rules.NewRateLimiter()
	for i := range 20 {
		if !l.Allow("alice", daytime.Add(time.Duration(i)*time.Second), 0) {
			t.Fatal("limit=0 should be unlimited")
		}
		if !l.Allow("alice", daytime.Add(time.Duration(i)*time.Second), -1) {
			t.Fatal("negative limit should be unlimited")
		}
	}

	var wg sync.WaitGroup
	for i := range 8 {
		wg.Add(1)
		go func(idx int) {
			defer wg.Done()
			for j := range 50 {
				l.Allow("shared", daytime.Add(time.Duration(idx*50+j)*time.Second), 6)
			}
		}(i)
	}
	wg.Wait()
}
