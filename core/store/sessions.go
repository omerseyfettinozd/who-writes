package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"strings"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// ListQuery filters and paginates session queries.
type ListQuery struct {
	Filter   string
	Query    string
	ChatID   string
	SenderID string
	Before   time.Time
	// BeforeID refines Before for ties: with both set, rows are returned
	// strictly after (Before, BeforeID) in (started_at DESC, id DESC) order.
	BeforeID string
	Limit    int
}

// SessionRow is a stored Session enriched with resolved display names.
type SessionRow struct {
	model.Session
	// ChatName/SenderName equal ChatTitle/SenderTitle (kept for compatibility).
	ChatName       string
	SenderName     string
	ChatTitle      string
	SenderTitle    string
	SenderSubtitle string
}

// UpsertSession inserts or updates a typing session.
func (s *Store) UpsertSession(ctx context.Context, sess model.Session) error {
	if strings.TrimSpace(sess.ID) == "" {
		return fmt.Errorf("%w: session id is required", ErrInvalidInput)
	}
	_, err := s.db.ExecContext(ctx, `
		INSERT INTO sessions(
			id, chat_id, sender_id, is_group, media, state, reason,
			started_at, last_signal_at, paused_at, ended_at,
			signals, typed_ms, notified
		) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
		ON CONFLICT(id) DO UPDATE SET
			chat_id        = excluded.chat_id,
			sender_id      = excluded.sender_id,
			is_group       = excluded.is_group,
			media          = excluded.media,
			state          = excluded.state,
			reason         = excluded.reason,
			started_at     = excluded.started_at,
			last_signal_at = excluded.last_signal_at,
			paused_at      = excluded.paused_at,
			ended_at       = excluded.ended_at,
			signals        = excluded.signals,
			typed_ms       = excluded.typed_ms,
			notified       = excluded.notified`,
		sess.ID,
		sess.ChatID,
		sess.SenderID,
		boolToInt(sess.IsGroup),
		sess.Media,
		sess.State,
		sess.Reason,
		sess.StartedAt.UnixMilli(),
		sess.LastSignalAt.UnixMilli(),
		nullTimeToMillis(sess.PausedAt),
		nullTimeToMillis(sess.EndedAt),
		sess.Signals,
		sess.TypedMs,
		boolToInt(sess.Notified),
	)
	if err != nil {
		return fmt.Errorf("store: upsert session %s: %w", sess.ID, err)
	}
	return nil
}

// GetSession returns a single session with resolved chat and sender names, or
// ErrNotFound if no matching row exists.
func (s *Store) GetSession(ctx context.Context, id string) (SessionRow, error) {
	row := s.db.QueryRowContext(ctx, `
		SELECT
			s.id, s.chat_id, s.sender_id, s.is_group, s.media, s.state, s.reason,
			s.started_at, s.last_signal_at, s.paused_at, s.ended_at,
			s.signals, s.typed_ms, s.notified,
			COALESCE(cc.name, ''), COALESCE(cc.push_name, ''), COALESCE(cc.member_count, 0),
			COALESCE(cs.name, ''), COALESCE(cs.push_name, '')
		FROM sessions s
		LEFT JOIN contacts cc ON cc.jid = s.chat_id
		LEFT JOIN contacts cs ON cs.jid = s.sender_id
		WHERE s.id = ?`, id)

	sr, err := scanSessionRow(row)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return SessionRow{}, ErrNotFound
		}
		return SessionRow{}, fmt.Errorf("store: get session %s: %w", id, err)
	}
	return sr, nil
}

// ListSessions returns sessions ordered by started_at DESC with optional
// filtering, Turkish-aware name search, and exclusive Before cursor pagination.
func (s *Store) ListSessions(ctx context.Context, q ListQuery) ([]SessionRow, *time.Time, error) {
	limit := q.Limit
	if limit <= 0 {
		limit = 50
	} else if limit > 200 {
		limit = 200
	}

	var where []string
	var args []any

	switch q.Filter {
	case "", "all":
	case "live":
		where = append(where, "s.state IN (?, ?)")
		args = append(args, model.SessionComposing, model.SessionPaused)
	case "ghost":
		where = append(where, "s.state = ?")
		args = append(args, model.SessionAbandoned)
	case "sent":
		where = append(where, "s.state = ?")
		args = append(args, model.SessionSent)
	case "audio":
		where = append(where, "s.media IN (?, ?)")
		args = append(args, model.MediaAudio, model.MediaMixed)
	case "groups":
		where = append(where, "s.is_group = 1")
	default:
		return nil, nil, fmt.Errorf("%w: unknown session filter %q", ErrInvalidInput, q.Filter)
	}

	if q.ChatID != "" {
		where = append(where, "s.chat_id = ?")
		args = append(args, q.ChatID)
	}
	if q.SenderID != "" {
		where = append(where, "s.sender_id = ?")
		args = append(args, q.SenderID)
	}
	if !q.Before.IsZero() {
		if q.BeforeID != "" {
			where = append(where, "(s.started_at < ? OR (s.started_at = ? AND s.id < ?))")
			args = append(args, q.Before.UnixMilli(), q.Before.UnixMilli(), q.BeforeID)
		} else {
			where = append(where, "s.started_at < ?")
			args = append(args, q.Before.UnixMilli())
		}
	}
	if strings.TrimSpace(q.Query) != "" {
		pat := likePattern(q.Query)
		where = append(where, `(cc.search_name LIKE ? ESCAPE '\' OR cs.search_name LIKE ? ESCAPE '\' OR LOWER(s.chat_id) LIKE ? ESCAPE '\' OR LOWER(s.sender_id) LIKE ? ESCAPE '\')`)
		args = append(args, pat, pat, pat, pat)
	}

	var b strings.Builder
	b.WriteString(`
		SELECT
			s.id, s.chat_id, s.sender_id, s.is_group, s.media, s.state, s.reason,
			s.started_at, s.last_signal_at, s.paused_at, s.ended_at,
			s.signals, s.typed_ms, s.notified,
			COALESCE(cc.name, ''), COALESCE(cc.push_name, ''), COALESCE(cc.member_count, 0),
			COALESCE(cs.name, ''), COALESCE(cs.push_name, '')
		FROM sessions s
		LEFT JOIN contacts cc ON cc.jid = s.chat_id
		LEFT JOIN contacts cs ON cs.jid = s.sender_id`)
	if len(where) > 0 {
		b.WriteString(" WHERE ")
		b.WriteString(strings.Join(where, " AND "))
	}
	b.WriteString(" ORDER BY s.started_at DESC, s.id DESC LIMIT ?")
	args = append(args, limit+1)

	rows, err := s.db.QueryContext(ctx, b.String(), args...)
	if err != nil {
		return nil, nil, fmt.Errorf("store: list sessions: %w", err)
	}
	defer rows.Close()

	items := make([]SessionRow, 0, limit)
	hasMore := false
	for rows.Next() {
		sr, err := scanSessionRow(rows)
		if err != nil {
			return nil, nil, fmt.Errorf("store: scan session: %w", err)
		}
		if len(items) == limit {
			hasMore = true
			break
		}
		items = append(items, sr)
	}
	if err := rows.Err(); err != nil {
		return nil, nil, fmt.Errorf("store: iterate sessions: %w", err)
	}

	var nextBefore *time.Time
	if hasMore && len(items) > 0 {
		t := items[len(items)-1].StartedAt
		nextBefore = &t
	}
	return items, nextBefore, nil
}

// DeleteSessions deletes either all sessions (when all is true) or the
// sessions matching ids. Returns the number of deleted rows.
func (s *Store) DeleteSessions(ctx context.Context, ids []string, all bool) (int, error) {
	if all {
		res, err := s.db.ExecContext(ctx, `DELETE FROM sessions`)
		if err != nil {
			return 0, fmt.Errorf("store: delete all sessions: %w", err)
		}
		n, err := res.RowsAffected()
		if err != nil {
			return 0, fmt.Errorf("store: delete all sessions rows affected: %w", err)
		}
		return int(n), nil
	}
	if len(ids) == 0 {
		return 0, nil
	}

	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return 0, fmt.Errorf("store: begin delete sessions: %w", err)
	}
	const chunkSize = 500
	var total int64
	for start := 0; start < len(ids); start += chunkSize {
		end := start + chunkSize
		if end > len(ids) {
			end = len(ids)
		}
		chunk := ids[start:end]
		placeholders := make([]string, len(chunk))
		args := make([]any, len(chunk))
		for i, id := range chunk {
			placeholders[i] = "?"
			args[i] = id
		}
		query := "DELETE FROM sessions WHERE id IN (" + strings.Join(placeholders, ",") + ")"
		res, err := tx.ExecContext(ctx, query, args...)
		if err != nil {
			_ = tx.Rollback()
			return 0, fmt.Errorf("store: delete sessions: %w", err)
		}
		n, err := res.RowsAffected()
		if err != nil {
			_ = tx.Rollback()
			return 0, fmt.Errorf("store: delete sessions rows affected: %w", err)
		}
		total += n
	}
	if err := tx.Commit(); err != nil {
		return 0, fmt.Errorf("store: commit delete sessions: %w", err)
	}
	return int(total), nil
}

// CloseDanglingSessions marks any still-open sessions (composing or paused) as
// unknown with reason disconnect and sets ended_at to now.
func (s *Store) CloseDanglingSessions(ctx context.Context, now time.Time) (int, error) {
	res, err := s.db.ExecContext(ctx, `
		UPDATE sessions
		SET state = ?, reason = ?, ended_at = ?
		WHERE state IN (?, ?)`,
		model.SessionUnknown,
		model.ReasonDisconnect,
		now.UnixMilli(),
		model.SessionComposing,
		model.SessionPaused,
	)
	if err != nil {
		return 0, fmt.Errorf("store: close dangling sessions: %w", err)
	}
	n, err := res.RowsAffected()
	if err != nil {
		return 0, fmt.Errorf("store: close dangling sessions rows affected: %w", err)
	}
	return int(n), nil
}

// Prune deletes sessions whose started_at is strictly older than olderThan.
func (s *Store) Prune(ctx context.Context, olderThan time.Time) (int, error) {
	res, err := s.db.ExecContext(ctx, `DELETE FROM sessions WHERE started_at < ?`, olderThan.UnixMilli())
	if err != nil {
		return 0, fmt.Errorf("store: prune sessions: %w", err)
	}
	n, err := res.RowsAffected()
	if err != nil {
		return 0, fmt.Errorf("store: prune sessions rows affected: %w", err)
	}
	return int(n), nil
}

type rowScanner interface {
	Scan(dest ...any) error
}

func scanSessionRow(sc rowScanner) (SessionRow, error) {
	var (
		sr          SessionRow
		isGroup     int
		notified    int
		startedMs   int64
		lastSigMs   int64
		pausedMs    sql.NullInt64
		endedMs     sql.NullInt64
		chatName    string
		chatPush    string
		chatMembers int
		senderName  string
		senderPush  string
	)
	err := sc.Scan(
		&sr.ID, &sr.ChatID, &sr.SenderID, &isGroup, &sr.Media, &sr.State, &sr.Reason,
		&startedMs, &lastSigMs, &pausedMs, &endedMs,
		&sr.Signals, &sr.TypedMs, &notified,
		&chatName, &chatPush, &chatMembers, &senderName, &senderPush,
	)
	if err != nil {
		return SessionRow{}, err
	}
	sr.IsGroup = isGroup != 0
	sr.Notified = notified != 0
	sr.StartedAt = time.UnixMilli(startedMs).UTC()
	sr.LastSignalAt = time.UnixMilli(lastSigMs).UTC()
	sr.PausedAt = millisToTimePtr(pausedMs)
	sr.EndedAt = millisToTimePtr(endedMs)
	chat := model.Describe(sr.ChatID, sr.IsGroup, chatName, chatPush, chatMembers)
	sender := model.Describe(sr.SenderID, false, senderName, senderPush, 0)
	sr.ChatTitle, sr.ChatName = chat.Title, chat.Title
	sr.SenderTitle, sr.SenderName = sender.Title, sender.Title
	sr.SenderSubtitle = sender.Subtitle
	return sr, nil
}
