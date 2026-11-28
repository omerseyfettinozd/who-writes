package store

import (
	"bytes"
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"strings"

	"github.com/oklog/ulid/v2"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

const settingsAppKey = "app"

// ListRules returns all configured rules ordered by most recently updated.
func (s *Store) ListRules(ctx context.Context) ([]model.Rule, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT id, group_id, contact_id, mode, vip, updated_at
		FROM rules
		ORDER BY updated_at DESC, id ASC`)
	if err != nil {
		return nil, fmt.Errorf("store: list rules: %w", err)
	}
	defer rows.Close()

	rules := make([]model.Rule, 0)
	for rows.Next() {
		var (
			r   model.Rule
			vip int
		)
		if err := rows.Scan(&r.ID, &r.GroupID, &r.ContactID, &r.Mode, &vip, &r.UpdatedAt); err != nil {
			return nil, fmt.Errorf("store: scan rule: %w", err)
		}
		r.VIP = vip != 0
		rules = append(rules, r)
	}
	if err := rows.Err(); err != nil {
		return nil, fmt.Errorf("store: iterate rules: %w", err)
	}
	return rules, nil
}

// SetRule inserts or updates a rule keyed by the unique pair (GroupID, ContactID).
// Generates a ULID when ID is empty and validates the notification mode.
func (s *Store) SetRule(ctx context.Context, r model.Rule) (model.Rule, error) {
	if !isValidMode(r.Mode) {
		return model.Rule{}, fmt.Errorf("%w: invalid rule mode %q", ErrInvalidInput, r.Mode)
	}
	if r.GroupID == "" && r.ContactID == "" {
		return model.Rule{}, fmt.Errorf("%w: rule must target a contact, group, or participant", ErrInvalidInput)
	}
	r.UpdatedAt = s.now().UnixMilli()

	if strings.TrimSpace(r.ID) != "" {
		var exists int
		err := s.db.QueryRowContext(ctx, `SELECT 1 FROM rules WHERE id = ?`, r.ID).Scan(&exists)
		switch {
		case err == nil:
			return s.updateRuleByID(ctx, r)
		case errors.Is(err, sql.ErrNoRows):
			// unknown id: fall through to upsert by target.
		default:
			return model.Rule{}, fmt.Errorf("store: lookup rule %s: %w", r.ID, err)
		}
	} else {
		r.ID = ulid.Make().String()
	}

	var (
		out model.Rule
		vip int
	)
	err := s.db.QueryRowContext(ctx, `
		INSERT INTO rules(id, group_id, contact_id, mode, vip, updated_at)
		VALUES (?, ?, ?, ?, ?, ?)
		ON CONFLICT(group_id, contact_id) DO UPDATE SET
			mode       = excluded.mode,
			vip        = excluded.vip,
			updated_at = excluded.updated_at
		RETURNING id, group_id, contact_id, mode, vip, updated_at`,
		r.ID, r.GroupID, r.ContactID, r.Mode, boolToInt(r.VIP), r.UpdatedAt,
	).Scan(&out.ID, &out.GroupID, &out.ContactID, &out.Mode, &vip, &out.UpdatedAt)
	if err != nil {
		return model.Rule{}, fmt.Errorf("store: set rule: %w", err)
	}
	out.VIP = vip != 0
	return out, nil
}

// updateRuleByID updates target, mode and vip of the existing rule r.ID. A
// target already used by a different rule yields ErrInvalidInput.
func (s *Store) updateRuleByID(ctx context.Context, r model.Rule) (model.Rule, error) {
	var other string
	err := s.db.QueryRowContext(ctx,
		`SELECT id FROM rules WHERE group_id = ? AND contact_id = ? AND id <> ?`,
		r.GroupID, r.ContactID, r.ID).Scan(&other)
	if err == nil {
		return model.Rule{}, fmt.Errorf("%w: another rule already targets this contact/group", ErrInvalidInput)
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return model.Rule{}, fmt.Errorf("store: check rule collision: %w", err)
	}

	var (
		out model.Rule
		vip int
	)
	err = s.db.QueryRowContext(ctx, `
		UPDATE rules SET group_id = ?, contact_id = ?, mode = ?, vip = ?, updated_at = ?
		WHERE id = ?
		RETURNING id, group_id, contact_id, mode, vip, updated_at`,
		r.GroupID, r.ContactID, r.Mode, boolToInt(r.VIP), r.UpdatedAt, r.ID,
	).Scan(&out.ID, &out.GroupID, &out.ContactID, &out.Mode, &vip, &out.UpdatedAt)
	if err != nil {
		return model.Rule{}, fmt.Errorf("store: update rule %s: %w", r.ID, err)
	}
	out.VIP = vip != 0
	return out, nil
}

// DeleteRule removes a rule by ID. Returns ErrNotFound if no matching rule exists.
func (s *Store) DeleteRule(ctx context.Context, id string) error {
	if strings.TrimSpace(id) == "" {
		return fmt.Errorf("%w: rule id is required", ErrInvalidInput)
	}
	res, err := s.db.ExecContext(ctx, `DELETE FROM rules WHERE id = ?`, id)
	if err != nil {
		return fmt.Errorf("store: delete rule %s: %w", id, err)
	}
	n, err := res.RowsAffected()
	if err != nil {
		return fmt.Errorf("store: delete rule rows affected: %w", err)
	}
	if n == 0 {
		return ErrNotFound
	}
	return nil
}

// GetSettings loads the stored Settings, falling back to model.DefaultSettings
// when none has been persisted yet.
func (s *Store) GetSettings(ctx context.Context) (model.Settings, error) {
	return loadSettings(ctx, s.db)
}

type settingsQuerier interface {
	QueryRowContext(ctx context.Context, query string, args ...any) *sql.Row
}

func loadSettings(ctx context.Context, q settingsQuerier) (model.Settings, error) {
	cfg := model.DefaultSettings()
	var raw string
	err := q.QueryRowContext(ctx, `SELECT value FROM settings WHERE key = ?`, settingsAppKey).Scan(&raw)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return cfg, nil
		}
		return model.Settings{}, fmt.Errorf("store: get settings: %w", err)
	}
	if err := json.Unmarshal([]byte(raw), &cfg); err != nil {
		return model.Settings{}, fmt.Errorf("store: unmarshal settings: %w", err)
	}
	return cfg, nil
}

// PatchSettings merges a partial JSON settings object onto the current
// settings, validates all fields, persists the result, and returns it.
func (s *Store) PatchSettings(ctx context.Context, patch json.RawMessage) (model.Settings, error) {
	trimmed := bytes.TrimSpace(patch)
	if len(trimmed) == 0 || trimmed[0] != '{' {
		return model.Settings{}, fmt.Errorf("%w: settings patch must be a JSON object", ErrInvalidInput)
	}

	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return model.Settings{}, fmt.Errorf("store: begin patch settings: %w", err)
	}

	cfg, err := loadSettings(ctx, tx)
	if err != nil {
		_ = tx.Rollback()
		return model.Settings{}, err
	}

	// Reject explicit nulls for nested objects that cannot be cleared.
	var top map[string]json.RawMessage
	if err := json.Unmarshal(trimmed, &top); err != nil {
		_ = tx.Rollback()
		return model.Settings{}, fmt.Errorf("%w: invalid settings JSON: %w", ErrInvalidInput, err)
	}
	for _, objKey := range []string{"quietHours", "timing"} {
		if raw, ok := top[objKey]; ok {
			t := bytes.TrimSpace(raw)
			if len(t) == 0 || t[0] != '{' {
				_ = tx.Rollback()
				return model.Settings{}, fmt.Errorf("%w: %s must be a JSON object", ErrInvalidInput, objKey)
			}
		}
	}

	dec := json.NewDecoder(bytes.NewReader(trimmed))
	dec.DisallowUnknownFields()
	if err := dec.Decode(&cfg); err != nil {
		_ = tx.Rollback()
		return model.Settings{}, fmt.Errorf("%w: decode settings patch: %w", ErrInvalidInput, err)
	}
	if err := dec.Decode(&struct{}{}); !errors.Is(err, io.EOF) {
		_ = tx.Rollback()
		return model.Settings{}, fmt.Errorf("%w: trailing data in settings patch", ErrInvalidInput)
	}

	if err := validateSettings(cfg); err != nil {
		_ = tx.Rollback()
		return model.Settings{}, err
	}

	encoded, err := json.Marshal(cfg)
	if err != nil {
		_ = tx.Rollback()
		return model.Settings{}, fmt.Errorf("store: marshal settings: %w", err)
	}
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO settings(key, value) VALUES (?, ?)
		ON CONFLICT(key) DO UPDATE SET value = excluded.value`,
		settingsAppKey, string(encoded),
	); err != nil {
		_ = tx.Rollback()
		return model.Settings{}, fmt.Errorf("store: save settings: %w", err)
	}
	if err := tx.Commit(); err != nil {
		return model.Settings{}, fmt.Errorf("store: commit settings: %w", err)
	}
	return cfg, nil
}

func validateSettings(cfg model.Settings) error {
	if !isValidMode(cfg.DefaultDmMode) {
		return fmt.Errorf("%w: invalid defaultDmMode %q", ErrInvalidInput, cfg.DefaultDmMode)
	}
	if !isValidMode(cfg.DefaultGroupMode) {
		return fmt.Errorf("%w: invalid defaultGroupMode %q", ErrInvalidInput, cfg.DefaultGroupMode)
	}
	if !isValidHHMM(cfg.QuietHours.Start) {
		return fmt.Errorf("%w: invalid quietHours.start %q (expected HH:MM)", ErrInvalidInput, cfg.QuietHours.Start)
	}
	if !isValidHHMM(cfg.QuietHours.End) {
		return fmt.Errorf("%w: invalid quietHours.end %q (expected HH:MM)", ErrInvalidInput, cfg.QuietHours.End)
	}
	seenDay := make(map[int]bool, len(cfg.QuietHours.Days))
	for _, d := range cfg.QuietHours.Days {
		if d < 1 || d > 7 {
			return fmt.Errorf("%w: quietHours.days value %d out of range 1..7", ErrInvalidInput, d)
		}
		if seenDay[d] {
			return fmt.Errorf("%w: duplicate day %d in quietHours.days", ErrInvalidInput, d)
		}
		seenDay[d] = true
	}
	if cfg.PausedUntil < 0 {
		return fmt.Errorf("%w: pausedUntil must be >= 0", ErrInvalidInput)
	}
	if cfg.RateLimitPer10Min < 1 || cfg.RateLimitPer10Min > 20 {
		return fmt.Errorf("%w: rateLimitPer10Min %d out of range 1..20", ErrInvalidInput, cfg.RateLimitPer10Min)
	}
	if cfg.Timing.ExpireAfterMs < 10_000 || cfg.Timing.ExpireAfterMs > 60_000 {
		return fmt.Errorf("%w: timing.expireAfterMs %d out of range 10000..60000", ErrInvalidInput, cfg.Timing.ExpireAfterMs)
	}
	if cfg.Timing.SendGraceMs < 2_000 || cfg.Timing.SendGraceMs > 15_000 {
		return fmt.Errorf("%w: timing.sendGraceMs %d out of range 2000..15000", ErrInvalidInput, cfg.Timing.SendGraceMs)
	}
	if cfg.Timing.MinGhostTypingMs < 500 || cfg.Timing.MinGhostTypingMs > 5_000 {
		return fmt.Errorf("%w: timing.minGhostTypingMs %d out of range 500..5000", ErrInvalidInput, cfg.Timing.MinGhostTypingMs)
	}
	if cfg.Timing.LateMessageWindowMs < 5_000 || cfg.Timing.LateMessageWindowMs > 60_000 {
		return fmt.Errorf("%w: timing.lateMessageWindowMs %d out of range 5000..60000", ErrInvalidInput, cfg.Timing.LateMessageWindowMs)
	}
	if cfg.RetentionDays < 0 || cfg.RetentionDays > 3650 {
		return fmt.Errorf("%w: retentionDays %d out of range 0..3650", ErrInvalidInput, cfg.RetentionDays)
	}
	if cfg.Language != "tr" && cfg.Language != "en" {
		return fmt.Errorf("%w: invalid language %q (expected tr or en)", ErrInvalidInput, cfg.Language)
	}
	return nil
}

func isValidMode(mode string) bool {
	switch mode {
	case model.ModeAll, model.ModeGhost, model.ModeLog, model.ModeOff:
		return true
	default:
		return false
	}
}

func isValidHHMM(s string) bool {
	if len(s) != 5 || s[2] != ':' {
		return false
	}
	h1, h2, m1, m2 := s[0], s[1], s[3], s[4]
	if h1 < '0' || h1 > '9' || h2 < '0' || h2 > '9' || m1 < '0' || m1 > '9' || m2 < '0' || m2 > '9' {
		return false
	}
	hour := int(h1-'0')*10 + int(h2-'0')
	minute := int(m1-'0')*10 + int(m2-'0')
	return hour >= 0 && hour <= 23 && minute >= 0 && minute <= 59
}
