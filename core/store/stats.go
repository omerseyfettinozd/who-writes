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

// Counts aggregates session totals for a time window.
type Counts struct {
	Total int `json:"total"`
	Ghost int `json:"ghost"`
	Sent  int `json:"sent"`
	Audio int `json:"audio"`
}

// RankedContact is an entry in the top-ghosters leaderboard.
type RankedContact struct {
	ID    string `json:"id"`
	Name  string `json:"name"`
	Count int    `json:"count"`
}

// Overview summarizes activity for today, the last 7 days, and top ghosters
// over the last 30 days.
type Overview struct {
	Today       Counts          `json:"today"`
	Week        Counts          `json:"week"`
	TopGhosters []RankedContact `json:"topGhosters"`
}

// ContactStats summarizes typing activity and time distributions for a single
// contact or group. DayHistogram index 0 is Monday and index 6 is Sunday.
type ContactStats struct {
	Total            int        `json:"total"`
	Ghost            int        `json:"ghost"`
	Sent             int        `json:"sent"`
	Audio            int        `json:"audio"`
	Blip             int        `json:"blip"`
	AvgTypedMs       int64      `json:"avgTypedMs"`
	LongestTypedMs   int64      `json:"longestTypedMs"`
	HourHistogram    [24]int    `json:"hourHistogram"`
	DayHistogram     [7]int     `json:"dayHistogram"`
	LastSeenTypingAt *time.Time `json:"lastSeenTypingAt"`
}

// Overview computes today's counts, 7-day counts (aligned to midnight in loc),
// and the top 5 ghosters over the trailing 30 days.
func (s *Store) Overview(ctx context.Context, now time.Time, loc *time.Location) (Overview, error) {
	if loc == nil {
		loc = time.UTC
	}
	localNow := now.In(loc)
	todayStart := time.Date(localNow.Year(), localNow.Month(), localNow.Day(), 0, 0, 0, 0, loc)
	weekStart := todayStart.AddDate(0, 0, -6)
	topSince := localNow.AddDate(0, 0, -30)

	todayMs := todayStart.UnixMilli()
	weekMs := weekStart.UnixMilli()

	ov := Overview{
		TopGhosters: make([]RankedContact, 0),
	}

	rows, err := s.db.QueryContext(ctx, `
		SELECT state, media, started_at
		FROM sessions
		WHERE started_at >= ?`, weekMs)
	if err != nil {
		return Overview{}, fmt.Errorf("store: overview counts: %w", err)
	}
	defer rows.Close()

	for rows.Next() {
		var (
			state     string
			media     string
			startedMs int64
		)
		if err := rows.Scan(&state, &media, &startedMs); err != nil {
			return Overview{}, fmt.Errorf("store: scan overview session: %w", err)
		}
		accumulateCount(&ov.Week, state, media)
		if startedMs >= todayMs {
			accumulateCount(&ov.Today, state, media)
		}
	}
	if err := rows.Err(); err != nil {
		return Overview{}, fmt.Errorf("store: iterate overview sessions: %w", err)
	}

	topRows, err := s.db.QueryContext(ctx, `
		SELECT s.sender_id, COUNT(*) AS cnt, COALESCE(c.name, ''), COALESCE(c.push_name, '')
		FROM sessions s
		LEFT JOIN contacts c ON c.jid = s.sender_id
		WHERE s.state = ? AND s.started_at >= ?
		GROUP BY s.sender_id
		ORDER BY cnt DESC, s.sender_id ASC
		LIMIT 5`, model.SessionAbandoned, topSince.UnixMilli())
	if err != nil {
		return Overview{}, fmt.Errorf("store: overview top ghosters: %w", err)
	}
	defer topRows.Close()

	for topRows.Next() {
		var (
			id       string
			cnt      int
			name     string
			pushName string
		)
		if err := topRows.Scan(&id, &cnt, &name, &pushName); err != nil {
			return Overview{}, fmt.Errorf("store: scan top ghoster: %w", err)
		}
		ov.TopGhosters = append(ov.TopGhosters, RankedContact{
			ID:    id,
			Name:  displayName(id, name, pushName),
			Count: cnt,
		})
	}
	if err := topRows.Err(); err != nil {
		return Overview{}, fmt.Errorf("store: iterate top ghosters: %w", err)
	}
	return ov, nil
}

func accumulateCount(c *Counts, state, media string) {
	c.Total++
	switch state {
	case model.SessionAbandoned:
		c.Ghost++
	case model.SessionSent:
		c.Sent++
	}
	if media == model.MediaAudio || media == model.MediaMixed {
		c.Audio++
	}
}

// ContactStats computes aggregate metrics and local-time histograms for a
// single contact (matched on sender_id) or group (matched on chat_id).
func (s *Store) ContactStats(ctx context.Context, id string, loc *time.Location) (ContactStats, error) {
	if loc == nil {
		loc = time.UTC
	}
	isGroup, err := s.isGroupID(ctx, id)
	if err != nil {
		return ContactStats{}, err
	}

	query := `SELECT state, media, typed_ms, started_at, last_signal_at FROM sessions WHERE sender_id = ? AND is_group = 0`
	if isGroup {
		query = `SELECT state, media, typed_ms, started_at, last_signal_at FROM sessions WHERE chat_id = ?`
	}

	rows, err := s.db.QueryContext(ctx, query, id)
	if err != nil {
		return ContactStats{}, fmt.Errorf("store: contact stats %s: %w", id, err)
	}
	defer rows.Close()

	var (
		stats       ContactStats
		sumTypedMs  int64
		maxSeenMs   int64
		hasLastSeen bool
	)
	for rows.Next() {
		var (
			state     string
			media     string
			typedMs   int64
			startedMs int64
			lastSigMs int64
		)
		if err := rows.Scan(&state, &media, &typedMs, &startedMs, &lastSigMs); err != nil {
			return ContactStats{}, fmt.Errorf("store: scan contact stats: %w", err)
		}
		stats.Total++
		switch state {
		case model.SessionAbandoned:
			stats.Ghost++
		case model.SessionSent:
			stats.Sent++
		case model.SessionBlip:
			stats.Blip++
		}
		if media == model.MediaAudio || media == model.MediaMixed {
			stats.Audio++
		}
		sumTypedMs += typedMs
		if typedMs > stats.LongestTypedMs {
			stats.LongestTypedMs = typedMs
		}

		localStart := time.UnixMilli(startedMs).In(loc)
		stats.HourHistogram[localStart.Hour()]++
		dayIdx := (int(localStart.Weekday()) + 6) % 7 // Monday=0 ... Sunday=6
		stats.DayHistogram[dayIdx]++

		seenMs := lastSigMs
		if startedMs > seenMs {
			seenMs = startedMs
		}
		if !hasLastSeen || seenMs > maxSeenMs {
			maxSeenMs = seenMs
			hasLastSeen = true
		}
	}
	if err := rows.Err(); err != nil {
		return ContactStats{}, fmt.Errorf("store: iterate contact stats: %w", err)
	}

	if stats.Total > 0 {
		stats.AvgTypedMs = sumTypedMs / int64(stats.Total)
	}
	if hasLastSeen {
		t := time.UnixMilli(maxSeenMs).UTC()
		stats.LastSeenTypingAt = &t
	}
	return stats, nil
}

func (s *Store) isGroupID(ctx context.Context, id string) (bool, error) {
	if strings.HasSuffix(id, "@g.us") {
		return true, nil
	}
	var isGroup int
	err := s.db.QueryRowContext(ctx, `SELECT is_group FROM contacts WHERE jid = ?`, id).Scan(&isGroup)
	if err != nil {
		if errors.Is(err, sql.ErrNoRows) {
			return false, nil
		}
		return false, fmt.Errorf("store: lookup contact kind %s: %w", id, err)
	}
	return isGroup != 0, nil
}

// CountsSince aggregates session counts for sessions started in [since, until).
func (s *Store) CountsSince(ctx context.Context, since, until time.Time) (Counts, error) {
	rows, err := s.db.QueryContext(ctx, `
		SELECT state, media
		FROM sessions
		WHERE started_at >= ? AND started_at < ?`, since.UnixMilli(), until.UnixMilli())
	if err != nil {
		return Counts{}, fmt.Errorf("store: counts since: %w", err)
	}
	defer rows.Close()

	var c Counts
	for rows.Next() {
		var state, media string
		if err := rows.Scan(&state, &media); err != nil {
			return Counts{}, fmt.Errorf("store: scan counts since: %w", err)
		}
		accumulateCount(&c, state, media)
	}
	if err := rows.Err(); err != nil {
		return Counts{}, fmt.Errorf("store: iterate counts since: %w", err)
	}
	return c, nil
}
