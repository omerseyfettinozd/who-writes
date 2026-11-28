// Package store implements the application SQLite database (app.db) using
// modernc.org/sqlite without cgo. See docs/ARCHITECTURE.md §8 and §9.
package store

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"time"

	"modernc.org/sqlite"
)

// Sentinel errors returned by Store methods.
var (
	ErrNotFound     = errors.New("store: not found")
	ErrInvalidInput = errors.New("store: invalid input")
)

var registerOnce sync.Once

// RegisterDriver registers the cgo-free modernc.org/sqlite driver under the
// name "sqlite3" expected by whatsmeow's sqlstore. Safe to call multiple times.
func RegisterDriver() {
	registerOnce.Do(func() {
		if !slices.Contains(sql.Drivers(), "sqlite3") {
			sql.Register("sqlite3", &sqlite.Driver{})
		}
	})
}

// DSN builds the SQLite connection string with foreign keys, WAL journal mode,
// and a 5 second busy timeout.
func DSN(path string) string {
	return "file:" + filepath.ToSlash(path) + "?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)&_pragma=temp_store(2)"
}

// Store wraps the application SQLite database.
type Store struct {
	db  *sql.DB
	now func() time.Time
}

// Open registers the sqlite3 driver, opens the SQLite database at path, and
// applies any pending schema migrations.
func Open(ctx context.Context, path string) (*Store, error) {
	if strings.TrimSpace(path) == "" {
		return nil, fmt.Errorf("%w: database path is required", ErrInvalidInput)
	}
	RegisterDriver()

	if path != ":memory:" && !strings.HasPrefix(path, "file:") {
		if dir := filepath.Dir(path); dir != "" && dir != "." {
			if err := os.MkdirAll(dir, 0o755); err != nil {
				return nil, fmt.Errorf("store: create database directory: %w", err)
			}
		}
	}

	db, err := sql.Open("sqlite3", DSN(path))
	if err != nil {
		return nil, fmt.Errorf("store: open sqlite: %w", err)
	}
	// Bound the pool to a single connection so WAL writes never collide on
	// SQLITE_BUSY and connection-scoped pragmas remain consistent.
	db.SetMaxOpenConns(1)
	db.SetMaxIdleConns(1)

	if err := db.PingContext(ctx); err != nil {
		_ = db.Close()
		return nil, fmt.Errorf("store: ping sqlite: %w", err)
	}

	s := &Store{
		db:  db,
		now: time.Now,
	}
	if err := s.migrate(ctx); err != nil {
		_ = db.Close()
		return nil, err
	}
	return s, nil
}

// Close closes the underlying database connection.
func (s *Store) Close() error {
	if s == nil || s.db == nil {
		return nil
	}
	if err := s.db.Close(); err != nil {
		return fmt.Errorf("store: close sqlite: %w", err)
	}
	return nil
}

type migration struct {
	version int
	stmts   []string
}

var migrations = []migration{
	{
		version: 1,
		stmts: []string{
			`CREATE TABLE sessions(
				id TEXT PRIMARY KEY,
				chat_id TEXT NOT NULL,
				sender_id TEXT NOT NULL,
				is_group INTEGER NOT NULL,
				media TEXT NOT NULL DEFAULT '',
				state TEXT NOT NULL,
				reason TEXT NOT NULL DEFAULT '',
				started_at INTEGER NOT NULL,
				last_signal_at INTEGER NOT NULL,
				paused_at INTEGER,
				ended_at INTEGER,
				signals INTEGER NOT NULL,
				typed_ms INTEGER NOT NULL,
				notified INTEGER NOT NULL DEFAULT 0
			)`,
			`CREATE INDEX idx_sessions_started ON sessions(started_at DESC)`,
			`CREATE INDEX idx_sessions_sender ON sessions(sender_id, started_at DESC)`,
			`CREATE INDEX idx_sessions_chat ON sessions(chat_id, started_at DESC)`,
			`CREATE TABLE contacts(
				jid TEXT PRIMARY KEY,
				lid TEXT,
				name TEXT,
				push_name TEXT,
				search_name TEXT NOT NULL DEFAULT '',
				is_group INTEGER NOT NULL DEFAULT 0,
				updated_at INTEGER NOT NULL
			)`,
			`CREATE INDEX idx_contacts_lid ON contacts(lid)`,
			`CREATE INDEX idx_contacts_search ON contacts(search_name)`,
			`CREATE TABLE lid_mappings(
				lid TEXT PRIMARY KEY,
				pn TEXT NOT NULL,
				updated_at INTEGER NOT NULL
			)`,
			`CREATE TABLE rules(
				id TEXT PRIMARY KEY,
				group_id TEXT NOT NULL DEFAULT '',
				contact_id TEXT NOT NULL DEFAULT '',
				mode TEXT NOT NULL,
				vip INTEGER NOT NULL DEFAULT 0,
				updated_at INTEGER NOT NULL,
				UNIQUE(group_id, contact_id)
			)`,
			`CREATE TABLE settings(
				key TEXT PRIMARY KEY,
				value TEXT NOT NULL
			)`,
		},
	},
	{
		// v2.1: contacts.name holds only the address-book name; member_count
		// is the joined-group participant count.
		version: 2,
		stmts: []string{
			`ALTER TABLE contacts ADD COLUMN member_count INTEGER NOT NULL DEFAULT 0`,
			// Older builds stored push name / phone as a fallback "name".
			`UPDATE contacts SET name = '' WHERE is_group = 0 AND name != '' AND (
				name = COALESCE(push_name, '') OR name = jid OR
				name = CASE WHEN instr(jid, '@') > 0 THEN substr(jid, 1, instr(jid, '@') - 1) ELSE jid END)`,
		},
	},
}

func (s *Store) migrate(ctx context.Context) error {
	if _, err := s.db.ExecContext(ctx, `
		CREATE TABLE IF NOT EXISTS schema_version(
			version INTEGER PRIMARY KEY,
			applied_at INTEGER NOT NULL
		)`); err != nil {
		return fmt.Errorf("store: ensure schema_version table: %w", err)
	}

	var current int
	if err := s.db.QueryRowContext(ctx, `SELECT COALESCE(MAX(version), 0) FROM schema_version`).Scan(&current); err != nil {
		return fmt.Errorf("store: read schema_version: %w", err)
	}

	for _, m := range migrations {
		if m.version <= current {
			continue
		}
		tx, err := s.db.BeginTx(ctx, nil)
		if err != nil {
			return fmt.Errorf("store: begin migration %d: %w", m.version, err)
		}
		for _, stmt := range m.stmts {
			if _, err := tx.ExecContext(ctx, stmt); err != nil {
				_ = tx.Rollback()
				return fmt.Errorf("store: apply migration %d: %w", m.version, err)
			}
		}
		if _, err := tx.ExecContext(ctx, `INSERT INTO schema_version(version, applied_at) VALUES (?, ?)`, m.version, s.now().UnixMilli()); err != nil {
			_ = tx.Rollback()
			return fmt.Errorf("store: record migration %d: %w", m.version, err)
		}
		if err := tx.Commit(); err != nil {
			return fmt.Errorf("store: commit migration %d: %w", m.version, err)
		}
	}
	return nil
}

func boolToInt(b bool) int {
	if b {
		return 1
	}
	return 0
}

func nullTimeToMillis(t *time.Time) sql.NullInt64 {
	if t == nil {
		return sql.NullInt64{}
	}
	return sql.NullInt64{Int64: t.UnixMilli(), Valid: true}
}

func millisToTimePtr(v sql.NullInt64) *time.Time {
	if !v.Valid {
		return nil
	}
	t := time.UnixMilli(v.Int64).UTC()
	return &t
}
