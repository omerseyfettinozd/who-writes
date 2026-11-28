package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strings"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// ContactQuery filters, sorts, and paginates contact queries.
type ContactQuery struct {
	Query  string
	Kind   string // contact|group|all|ruled
	Sort   string // ghost|name|recent
	Limit  int
	Offset int
}

// UpsertContacts inserts or updates contacts in a single transaction, updating
// their Turkish-folded search_name and any associated LID mappings.
func (s *Store) UpsertContacts(ctx context.Context, contacts []model.Contact) error {
	if len(contacts) == 0 {
		return nil
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("store: begin upsert contacts: %w", err)
	}

	nowMs := s.now().UnixMilli()
	for _, c := range contacts {
		if strings.TrimSpace(c.ID) == "" {
			_ = tx.Rollback()
			return fmt.Errorf("%w: contact id is required", ErrInvalidInput)
		}
		updatedAt := c.UpdatedAt
		if updatedAt == 0 {
			updatedAt = nowMs
		}
		c.PushName = model.CleanPushName(c.PushName)
		if c.PushName == "" && !c.IsGroup {
			// Keep a push name learned from messages/events when the sync
			// source (address book) does not carry one.
			var prev sql.NullString
			err := tx.QueryRowContext(ctx, `SELECT push_name FROM contacts WHERE jid = ?`, c.ID).Scan(&prev)
			if err != nil && !errors.Is(err, sql.ErrNoRows) {
				_ = tx.Rollback()
				return fmt.Errorf("store: read push name %s: %w", c.ID, err)
			}
			c.PushName = model.CleanPushName(prev.String)
		}
		searchName := buildSearchName(c.ID, c.Name, c.PushName)
		memberCount := c.MemberCount
		if !c.IsGroup || memberCount < 0 {
			memberCount = 0
		}
		if _, err := tx.ExecContext(ctx, `
			INSERT INTO contacts(jid, lid, name, push_name, search_name, is_group, member_count, updated_at)
			VALUES (?, ?, ?, ?, ?, ?, ?, ?)
			ON CONFLICT(jid) DO UPDATE SET
				lid          = CASE WHEN excluded.lid != '' THEN excluded.lid ELSE contacts.lid END,
				name         = excluded.name,
				push_name    = excluded.push_name,
				search_name  = excluded.search_name,
				is_group     = excluded.is_group,
				member_count = CASE WHEN excluded.member_count > 0 THEN excluded.member_count ELSE contacts.member_count END,
				updated_at   = excluded.updated_at`,
			c.ID, c.LID, c.Name, c.PushName, searchName, boolToInt(c.IsGroup), memberCount, updatedAt,
		); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("store: upsert contact %s: %w", c.ID, err)
		}
		if c.LID != "" && !c.IsGroup {
			if _, err := tx.ExecContext(ctx, `
				INSERT INTO lid_mappings(lid, pn, updated_at) VALUES (?, ?, ?)
				ON CONFLICT(lid) DO UPDATE SET pn = excluded.pn, updated_at = excluded.updated_at`,
				c.LID, c.ID, updatedAt,
			); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("store: upsert lid mapping for %s: %w", c.ID, err)
			}
		}
	}

	if err := tx.Commit(); err != nil {
		return fmt.Errorf("store: commit upsert contacts: %w", err)
	}
	return nil
}

// SetPushName records a WhatsApp push name for jid. Meaningless names are
// ignored. It reports whether the stored value changed; unknown contacts get a
// new row (name stays empty).
func (s *Store) SetPushName(ctx context.Context, jid, pushName string) (bool, error) {
	pushName = model.CleanPushName(pushName)
	if strings.TrimSpace(jid) == "" || pushName == "" || model.IsGroupID(jid) {
		return false, nil
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return false, fmt.Errorf("store: begin set push name: %w", err)
	}
	var name, prev sql.NullString
	err = tx.QueryRowContext(ctx, `SELECT name, push_name FROM contacts WHERE jid = ?`, jid).Scan(&name, &prev)
	exists := err == nil
	if err != nil && !errors.Is(err, sql.ErrNoRows) {
		_ = tx.Rollback()
		return false, fmt.Errorf("store: read push name %s: %w", jid, err)
	}
	if exists && prev.String == pushName {
		_ = tx.Rollback()
		return false, nil
	}
	nowMs := s.now().UnixMilli()
	searchName := buildSearchName(jid, name.String, pushName)
	if exists {
		_, err = tx.ExecContext(ctx, `UPDATE contacts SET push_name = ?, search_name = ?, updated_at = ? WHERE jid = ?`,
			pushName, searchName, nowMs, jid)
	} else {
		lid := ""
		if model.IsLIDID(jid) {
			lid = jid
		}
		_, err = tx.ExecContext(ctx, `INSERT INTO contacts(jid, lid, name, push_name, search_name, is_group, updated_at) VALUES (?, ?, '', ?, ?, 0, ?)`,
			jid, lid, pushName, searchName, nowMs)
	}
	if err != nil {
		_ = tx.Rollback()
		return false, fmt.Errorf("store: set push name %s: %w", jid, err)
	}
	if err := tx.Commit(); err != nil {
		return false, fmt.Errorf("store: commit set push name: %w", err)
	}
	return true, nil
}

// GetContact returns a contact enriched with GhostCount, Mode, VIP, and Phone,
// or ErrNotFound if no matching row exists.
func (s *Store) GetContact(ctx context.Context, id string) (model.Contact, error) {
	row := s.db.QueryRowContext(ctx, `
		SELECT
			c.jid, COALESCE(c.lid, ''), COALESCE(c.name, ''), COALESCE(c.push_name, ''),
			c.is_group, c.updated_at, c.member_count,
			CASE WHEN c.is_group = 1
				THEN (SELECT COUNT(*) FROM sessions s WHERE s.chat_id = c.jid AND s.state = ?)
				ELSE (SELECT COUNT(*) FROM sessions s WHERE s.sender_id = c.jid AND s.state = ?)
			END AS ghost_count,
			COALESCE(r.mode, ''), COALESCE(r.vip, 0)
		FROM contacts c
		LEFT JOIN rules r ON (
			(c.is_group = 0 AND r.group_id = '' AND r.contact_id = c.jid) OR
			(c.is_group = 1 AND r.group_id = c.jid AND r.contact_id = '')
		)
		WHERE c.jid = ?`, model.SessionAbandoned, model.SessionAbandoned, id)

	c, err := scanContact(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return model.Contact{}, ErrNotFound
		}
		return model.Contact{}, fmt.Errorf("store: get contact %s: %w", id, err)
	}
	return c, nil
}

// ListContacts returns contacts matching q with GhostCount, Mode, and VIP populated.
func (s *Store) ListContacts(ctx context.Context, q ContactQuery) ([]model.Contact, error) {
	var (
		where []string
		args  []any
	)
	args = append(args, model.SessionAbandoned, model.SessionAbandoned)

	switch q.Kind {
	case "", "all":
	case "contact":
		where = append(where, "c.is_group = 0")
	case "group":
		where = append(where, "c.is_group = 1")
	case "ruled":
		where = append(where, "r.id IS NOT NULL")
	default:
		return nil, fmt.Errorf("%w: unknown contact kind %q", ErrInvalidInput, q.Kind)
	}

	if strings.TrimSpace(q.Query) != "" {
		pat := likePattern(q.Query)
		where = append(where, `(c.search_name LIKE ? ESCAPE '\' OR LOWER(c.jid) LIKE ? ESCAPE '\')`)
		args = append(args, pat, pat)
	}

	var orderBy string
	switch q.Sort {
	case "", "name":
		orderBy = "COALESCE(NULLIF(c.search_name, ''), LOWER(c.jid)) ASC, c.jid ASC"
	case "ghost":
		orderBy = "ghost_count DESC, COALESCE(NULLIF(c.search_name, ''), LOWER(c.jid)) ASC, c.jid ASC"
	case "recent":
		orderBy = "COALESCE(last_typing_at, 0) DESC, COALESCE(NULLIF(c.search_name, ''), LOWER(c.jid)) ASC, c.jid ASC"
	default:
		return nil, fmt.Errorf("%w: unknown contact sort %q", ErrInvalidInput, q.Sort)
	}

	var b strings.Builder
	b.WriteString(`
		SELECT
			c.jid, COALESCE(c.lid, ''), COALESCE(c.name, ''), COALESCE(c.push_name, ''),
			c.is_group, c.updated_at, c.member_count,
			CASE WHEN c.is_group = 1
				THEN (SELECT COUNT(*) FROM sessions s WHERE s.chat_id = c.jid AND s.state = ?)
				ELSE (SELECT COUNT(*) FROM sessions s WHERE s.sender_id = c.jid AND s.state = ?)
			END AS ghost_count,
			COALESCE(r.mode, ''), COALESCE(r.vip, 0),
			CASE WHEN c.is_group = 1
				THEN (SELECT MAX(s.started_at) FROM sessions s WHERE s.chat_id = c.jid)
				ELSE (SELECT MAX(s.started_at) FROM sessions s WHERE s.sender_id = c.jid)
			END AS last_typing_at
		FROM contacts c
		LEFT JOIN rules r ON (
			(c.is_group = 0 AND r.group_id = '' AND r.contact_id = c.jid) OR
			(c.is_group = 1 AND r.group_id = c.jid AND r.contact_id = '')
		)`)
	if len(where) > 0 {
		b.WriteString(" WHERE ")
		b.WriteString(strings.Join(where, " AND "))
	}
	b.WriteString(" ORDER BY ")
	b.WriteString(orderBy)

	offset := q.Offset
	if offset < 0 {
		offset = 0
	}
	if q.Limit > 0 {
		b.WriteString(" LIMIT ? OFFSET ?")
		args = append(args, q.Limit, offset)
	} else if offset > 0 {
		b.WriteString(" LIMIT -1 OFFSET ?")
		args = append(args, offset)
	}

	rows, err := s.db.QueryContext(ctx, b.String(), args...)
	if err != nil {
		return nil, fmt.Errorf("store: list contacts: %w", err)
	}
	defer rows.Close()

	items := make([]model.Contact, 0)
	for rows.Next() {
		var (
			c          model.Contact
			isGroup    int
			vip        int
			lastTyping sql.NullInt64
		)
		if err := rows.Scan(
			&c.ID, &c.LID, &c.Name, &c.PushName,
			&isGroup, &c.UpdatedAt, &c.MemberCount, &c.GhostCount,
			&c.Mode, &vip, &lastTyping,
		); err != nil {
			return nil, fmt.Errorf("store: scan contact: %w", err)
		}
		c.IsGroup = isGroup != 0
		c.VIP = vip != 0
		if !c.IsGroup {
			c.Phone = model.PhoneDigits(c.ID)
		}
		c.IsSaved = strings.TrimSpace(c.Name) != ""
		items = append(items, c)
	}
	if err := rows.Err(); err != nil {
		return nil, fmt.Errorf("store: iterate contacts: %w", err)
	}
	return items, nil
}

// PutLIDMapping caches a LID -> PN JID mapping and updates the matching contact
// row if one already exists.
func (s *Store) PutLIDMapping(ctx context.Context, lid, pn string) error {
	if strings.TrimSpace(lid) == "" || strings.TrimSpace(pn) == "" {
		return fmt.Errorf("%w: lid and pn are required", ErrInvalidInput)
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return fmt.Errorf("store: begin put lid mapping: %w", err)
	}
	nowMs := s.now().UnixMilli()
	if _, err := tx.ExecContext(ctx, `
		INSERT INTO lid_mappings(lid, pn, updated_at) VALUES (?, ?, ?)
		ON CONFLICT(lid) DO UPDATE SET pn = excluded.pn, updated_at = excluded.updated_at`,
		lid, pn, nowMs,
	); err != nil {
		_ = tx.Rollback()
		return fmt.Errorf("store: put lid mapping: %w", err)
	}
	if _, err := tx.ExecContext(ctx, `UPDATE contacts SET lid = ?, updated_at = ? WHERE jid = ?`, lid, nowMs, pn); err != nil {
		_ = tx.Rollback()
		return fmt.Errorf("store: sync contact lid: %w", err)
	}
	if err := tx.Commit(); err != nil {
		return fmt.Errorf("store: commit put lid mapping: %w", err)
	}
	return nil
}

// ResolveLID resolves a WhatsApp LID to a canonical PN JID from the cache or
// contacts table.
func (s *Store) ResolveLID(ctx context.Context, lid string) (string, bool, error) {
	if strings.TrimSpace(lid) == "" {
		return "", false, nil
	}
	var pn string
	err := s.db.QueryRowContext(ctx, `SELECT pn FROM lid_mappings WHERE lid = ?`, lid).Scan(&pn)
	if err == nil {
		return pn, true, nil
	}
	if !errors.Is(err, sql.ErrNoRows) {
		return "", false, fmt.Errorf("store: resolve lid %s: %w", lid, err)
	}
	err = s.db.QueryRowContext(ctx, `SELECT jid FROM contacts WHERE lid = ? LIMIT 1`, lid).Scan(&pn)
	if err == nil {
		return pn, true, nil
	}
	if errors.Is(err, sql.ErrNoRows) {
		return "", false, nil
	}
	return "", false, fmt.Errorf("store: resolve lid from contacts %s: %w", lid, err)
}

func scanContact(sc rowScanner) (model.Contact, error) {
	var (
		c       model.Contact
		isGroup int
		vip     int
	)
	if err := sc.Scan(
		&c.ID, &c.LID, &c.Name, &c.PushName,
		&isGroup, &c.UpdatedAt, &c.MemberCount, &c.GhostCount,
		&c.Mode, &vip,
	); err != nil {
		return model.Contact{}, err
	}
	c.IsGroup = isGroup != 0
	c.VIP = vip != 0
	if !c.IsGroup {
		c.Phone = model.PhoneDigits(c.ID)
	}
	c.IsSaved = strings.TrimSpace(c.Name) != ""
	return c, nil
}
