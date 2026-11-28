package engine_test

import (
	"context"
	"fmt"
	"sync"
	"testing"
	"time"

	"github.com/oklog/ulid/v2"
	"github.com/omerseyfettinozd/who-writes/core/engine"
	"github.com/omerseyfettinozd/who-writes/core/engine/clocktest"
	"github.com/omerseyfettinozd/who-writes/core/model"
)

var (
	baseTime = time.Date(2026, 11, 28, 14, 0, 0, 0, time.UTC)
	dmAlice  = model.Identity{ChatID: "905551112233@s.whatsapp.net", SenderID: "905551112233@s.whatsapp.net"}
	dmBob    = model.Identity{ChatID: "905554445566@s.whatsapp.net", SenderID: "905554445566@s.whatsapp.net"}
	grpAlice = model.Identity{ChatID: "120363000000001@g.us", SenderID: "905551112233@s.whatsapp.net", IsGroup: true}
	grpBob   = model.Identity{ChatID: "120363000000001@g.us", SenderID: "905554445566@s.whatsapp.net", IsGroup: true}
)

type testHarness struct {
	t      *testing.T
	clk    *clocktest.Fake
	eng    *engine.Engine
	cancel context.CancelFunc
	done   chan error
}

func newHarness(t *testing.T, timing model.Timing) *testHarness {
	t.Helper()
	clk := clocktest.NewFake(baseTime)
	seq := 0
	idFn := func(time.Time) string {
		seq++
		return fmt.Sprintf("sess-%03d", seq)
	}
	eng := engine.New(clk, timing, idFn)
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() {
		done <- eng.Run(ctx)
	}()
	h := &testHarness{t: t, clk: clk, eng: eng, cancel: cancel, done: done}
	t.Cleanup(func() {
		cancel()
		<-done
	})
	return h
}

func (h *testHarness) nextEvent() model.EngineEvent {
	h.t.Helper()
	select {
	case ev := <-h.eng.Events():
		return ev
	case <-time.After(2 * time.Second):
		h.t.Fatal("timed out waiting for EngineEvent")
		return model.EngineEvent{}
	}
}

func (h *testHarness) assertNoEvent() {
	h.t.Helper()
	// Snapshot synchronizes with the actor FIFO queue so any event caused by
	// prior inputs would already be in Events().
	_ = h.eng.Snapshot()
	select {
	case ev := <-h.eng.Events():
		h.t.Fatalf("unexpected EngineEvent: kind=%s session=%+v", ev.Kind, ev.Session)
	default:
	}
}

func (h *testHarness) advanceAndFlush(d time.Duration) {
	h.clk.Advance(d)
	_ = h.eng.Snapshot()
}

func TestTransitionsTable(t *testing.T) {
	timing := model.DefaultTiming()

	tests := []struct {
		name string
		run  func(t *testing.T, h *testHarness)
	}{
		{
			name: "composing_from_idle_starts_session",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, Media: model.MediaText, At: h.clk.Now()})
				ev := h.nextEvent()
				if ev.Kind != model.TypingStarted {
					t.Fatalf("kind = %v, want TypingStarted", ev.Kind)
				}
				s := ev.Session
				if s.ID != "sess-001" || s.State != model.SessionComposing || s.Signals != 1 || s.Media != model.MediaText {
					t.Fatalf("unexpected session: %+v", s)
				}
				if !s.StartedAt.Equal(baseTime) || !s.LastSignalAt.Equal(baseTime) || s.PausedAt != nil || s.EndedAt != nil {
					t.Fatalf("unexpected timestamps: %+v", s)
				}
				if snap := h.eng.Snapshot(); len(snap) != 1 || snap[0].ID != "sess-001" {
					t.Fatalf("Snapshot() = %+v, want 1 open session", snap)
				}
			},
		},
		{
			name: "composing_from_composing_renews_expire_and_increments_signals",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(20 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				ev := h.nextEvent()
				if ev.Kind != model.TypingUpdated {
					t.Fatalf("kind = %v, want TypingUpdated", ev.Kind)
				}
				if ev.Session.ID != "sess-001" || ev.Session.Signals != 2 || !ev.Session.LastSignalAt.Equal(baseTime.Add(20*time.Second)) {
					t.Fatalf("unexpected updated session: %+v", ev.Session)
				}

				// Original 25s expire would be at t=25s; advancing 10s (t=30s) must NOT expire.
				h.advanceAndFlush(10 * time.Second)
				h.assertNoEvent()
				if len(h.eng.Snapshot()) != 1 {
					t.Fatal("session expired early despite composing refresh")
				}

				// Advancing another 15s (25s after second composing, t=45s) triggers timeout.
				h.clk.Advance(15 * time.Second)
				end := h.nextEvent()
				if end.Kind != model.SessionEnded || end.Session.State != model.SessionAbandoned || end.Session.Reason != model.ReasonTimeout {
					t.Fatalf("end = %+v, want SessionEnded abandoned/timeout", end)
				}
				if end.Session.TypedMs != 20000 {
					t.Fatalf("TypedMs = %d, want 20000", end.Session.TypedMs)
				}
				if end.Session.EndedAt == nil || !end.Session.EndedAt.Equal(baseTime.Add(45*time.Second)) {
					t.Fatalf("EndedAt = %v, want %v", end.Session.EndedAt, baseTime.Add(45*time.Second))
				}
			},
		},
		{
			name: "paused_from_composing_then_grace_abandoned",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(4 * time.Second)
				pausedAt := h.clk.Now()
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: pausedAt})
				upd := h.nextEvent()
				if upd.Kind != model.TypingUpdated || upd.Session.State != model.SessionPaused {
					t.Fatalf("upd = %+v, want TypingUpdated paused", upd)
				}
				if upd.Session.PausedAt == nil || !upd.Session.PausedAt.Equal(pausedAt) {
					t.Fatalf("PausedAt = %v, want %v", upd.Session.PausedAt, pausedAt)
				}
				if upd.Session.Signals != 1 {
					t.Fatalf("Signals = %d, want 1 (paused must not increment signals)", upd.Session.Signals)
				}

				// Still open at 5s of 6s grace.
				h.advanceAndFlush(5 * time.Second)
				h.assertNoEvent()

				// Closes at 6s grace.
				h.clk.Advance(1 * time.Second)
				end := h.nextEvent()
				if end.Kind != model.SessionEnded || end.Session.State != model.SessionAbandoned || end.Session.Reason != model.ReasonPaused {
					t.Fatalf("end = %+v, want abandoned/paused", end)
				}
				if end.Session.TypedMs != 4000 {
					t.Fatalf("TypedMs = %d, want 4000", end.Session.TypedMs)
				}
				if end.Session.EndedAt == nil || !end.Session.EndedAt.Equal(baseTime.Add(10*time.Second)) {
					t.Fatalf("EndedAt = %v, want %v", end.Session.EndedAt, baseTime.Add(10*time.Second))
				}
			},
		},
		{
			name: "paused_to_composing_resumes_same_session_and_cancels_grace",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				start := h.nextEvent()

				h.clk.Advance(3 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(4 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				resumed := h.nextEvent()
				if resumed.Kind != model.TypingUpdated {
					t.Fatalf("kind = %v, want TypingUpdated", resumed.Kind)
				}
				if resumed.Session.ID != start.Session.ID {
					t.Fatalf("session ID changed: %s != %s", resumed.Session.ID, start.Session.ID)
				}
				if resumed.Session.State != model.SessionComposing || resumed.Session.PausedAt != nil || resumed.Session.Signals != 2 {
					t.Fatalf("unexpected resumed session: %+v", resumed.Session)
				}

				// Past the old grace window (3+6=9s): advancing 5s (to t=12s) must NOT close.
				h.advanceAndFlush(5 * time.Second)
				h.assertNoEvent()
				if snap := h.eng.Snapshot(); len(snap) != 1 || snap[0].State != model.SessionComposing {
					t.Fatalf("Snapshot = %+v, want open composing session", snap)
				}
			},
		},
		{
			name: "paused_from_idle_and_paused_from_paused_ignored",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				h.assertNoEvent()

				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(2 * time.Second)
				firstPause := h.clk.Now()
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: firstPause})
				_ = h.nextEvent()

				// Second paused must be ignored and must not reset grace timer or PausedAt.
				h.clk.Advance(4 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				h.assertNoEvent()

				// 2s later = 6s after firstPause -> grace fires.
				h.clk.Advance(2 * time.Second)
				end := h.nextEvent()
				if end.Kind != model.SessionEnded || end.Session.State != model.SessionAbandoned || end.Session.TypedMs != 2000 {
					t.Fatalf("end = %+v, want abandoned with TypedMs=2000", end)
				}
			},
		},
		{
			name: "message_from_composing_closes_as_sent",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(5 * time.Second)
				h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "m1", At: h.clk.Now()})
				end := h.nextEvent()
				if end.Kind != model.SessionEnded || end.Session.State != model.SessionSent || end.Session.Reason != model.ReasonNone {
					t.Fatalf("end = %+v, want sent/empty-reason", end)
				}
				if end.Session.TypedMs != 5000 {
					t.Fatalf("TypedMs = %d, want 5000", end.Session.TypedMs)
				}
				if len(h.eng.Snapshot()) != 0 {
					t.Fatal("session still open after message")
				}
				// Advancing past expire must not emit anything.
				h.advanceAndFlush(30 * time.Second)
				h.assertNoEvent()
			},
		},
		{
			name: "message_from_paused_within_grace_closes_as_sent",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(4 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				_ = h.nextEvent()

				h.clk.Advance(2 * time.Second)
				h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "m2", At: h.clk.Now()})
				end := h.nextEvent()
				if end.Kind != model.SessionEnded || end.Session.State != model.SessionSent || end.Session.Reason != model.ReasonNone {
					t.Fatalf("end = %+v, want sent", end)
				}
				if end.Session.TypedMs != 4000 {
					t.Fatalf("TypedMs = %d, want 4000 (pausedAt - startedAt)", end.Session.TypedMs)
				}
				h.advanceAndFlush(10 * time.Second)
				h.assertNoEvent()
			},
		},
		{
			name: "message_from_idle_ignored",
			run: func(t *testing.T, h *testHarness) {
				h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "m0", At: h.clk.Now()})
				h.assertNoEvent()
			},
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			h := newHarness(t, timing)
			tc.run(t, h)
		})
	}
}

func TestBlipRules(t *testing.T) {
	timing := model.DefaultTiming() // MinGhostTypingMs = 1500

	tests := []struct {
		name      string
		setup     func(h *testHarness)
		wantState string
		wantReas  string
		wantTyped int64
	}{
		{
			name: "single_signal_paused_under_min_is_blip",
			setup: func(h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(1499 * time.Millisecond)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(6 * time.Second)
			},
			wantState: model.SessionBlip,
			wantReas:  model.ReasonPaused,
			wantTyped: 1499,
		},
		{
			name: "single_signal_paused_exact_min_is_abandoned",
			setup: func(h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(1500 * time.Millisecond)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(6 * time.Second)
			},
			wantState: model.SessionAbandoned,
			wantReas:  model.ReasonPaused,
			wantTyped: 1500,
		},
		{
			name: "two_signals_under_min_is_abandoned",
			setup: func(h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(500 * time.Millisecond)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(500 * time.Millisecond)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(6 * time.Second)
			},
			wantState: model.SessionAbandoned,
			wantReas:  model.ReasonPaused,
			wantTyped: 1000,
		},
		{
			name: "single_composing_timeout_typed_zero_is_blip",
			setup: func(h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(25 * time.Second)
			},
			wantState: model.SessionBlip,
			wantReas:  model.ReasonTimeout,
			wantTyped: 0,
		},
		{
			name: "two_composing_timeout_is_abandoned",
			setup: func(h *testHarness) {
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(1 * time.Second)
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
				_ = h.nextEvent()
				h.clk.Advance(25 * time.Second)
			},
			wantState: model.SessionAbandoned,
			wantReas:  model.ReasonTimeout,
			wantTyped: 1000,
		},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			h := newHarness(t, timing)
			tc.setup(h)
			ev := h.nextEvent()
			if ev.Kind != model.SessionEnded {
				t.Fatalf("kind = %v, want SessionEnded", ev.Kind)
			}
			if ev.Session.State != tc.wantState || ev.Session.Reason != tc.wantReas || ev.Session.TypedMs != tc.wantTyped {
				t.Fatalf("got (state=%s, reason=%s, typedMs=%d), want (%s, %s, %d)",
					ev.Session.State, ev.Session.Reason, ev.Session.TypedMs,
					tc.wantState, tc.wantReas, tc.wantTyped)
			}
		})
	}
}

func TestMediaTransitions(t *testing.T) {
	tests := []struct {
		name      string
		medias    []string
		withPause bool
		wantMedia string
	}{
		{name: "text_only", medias: []string{model.MediaText, model.MediaText}, wantMedia: model.MediaText},
		{name: "audio_only", medias: []string{model.MediaAudio, model.MediaAudio}, wantMedia: model.MediaAudio},
		{name: "text_then_audio_is_mixed", medias: []string{model.MediaText, model.MediaAudio}, wantMedia: model.MediaMixed},
		{name: "audio_then_text_is_mixed", medias: []string{model.MediaAudio, model.MediaText}, wantMedia: model.MediaMixed},
		{name: "mixed_stays_mixed", medias: []string{model.MediaText, model.MediaAudio, model.MediaText}, wantMedia: model.MediaMixed},
		{name: "text_paused_then_audio_is_mixed", medias: []string{model.MediaText, model.MediaAudio}, withPause: true, wantMedia: model.MediaMixed},
	}

	for _, tc := range tests {
		t.Run(tc.name, func(t *testing.T) {
			h := newHarness(t, model.DefaultTiming())
			var last model.EngineEvent
			for i, m := range tc.medias {
				if i > 0 {
					h.clk.Advance(time.Second)
				}
				if i == 1 && tc.withPause {
					h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
					_ = h.nextEvent()
					h.clk.Advance(time.Second)
				}
				h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, Media: m, At: h.clk.Now()})
				last = h.nextEvent()
			}
			if last.Session.Media != tc.wantMedia {
				t.Fatalf("Media = %q, want %q", last.Session.Media, tc.wantMedia)
			}
		})
	}
}

func TestLateMessageCorrection(t *testing.T) {
	timing := model.DefaultTiming() // SendGrace=6s, LateMessageWindow=20s

	t.Run("abandoned_corrected_within_window", func(t *testing.T) {
		h := newHarness(t, timing)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(3 * time.Second)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(6 * time.Second)
		ended := h.nextEvent()
		if ended.Session.State != model.SessionAbandoned {
			t.Fatalf("state = %s, want abandoned", ended.Session.State)
		}

		// Message arrives at exact upper boundary (20s after ended).
		h.clk.Advance(20 * time.Second)
		msgAt := h.clk.Now()
		h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "late-1", At: msgAt})
		corr := h.nextEvent()
		if corr.Kind != model.SessionCorrected {
			t.Fatalf("kind = %v, want SessionCorrected", corr.Kind)
		}
		if corr.Session.ID != ended.Session.ID || corr.Session.State != model.SessionSent || corr.Session.Reason != model.ReasonLateMessage {
			t.Fatalf("unexpected corrected session: %+v", corr.Session)
		}
		if corr.Session.TypedMs != 3000 {
			t.Fatalf("TypedMs = %d, want 3000", corr.Session.TypedMs)
		}
		if corr.Session.EndedAt == nil || !corr.Session.EndedAt.Equal(msgAt) {
			t.Fatalf("EndedAt = %v, want %v", corr.Session.EndedAt, msgAt)
		}

		// A second message must NOT trigger another correction.
		h.clk.Advance(time.Second)
		h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "late-2", At: h.clk.Now()})
		h.assertNoEvent()
	})

	t.Run("blip_corrected_within_window", func(t *testing.T) {
		h := newHarness(t, timing)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(500 * time.Millisecond)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(6 * time.Second)
		ended := h.nextEvent()
		if ended.Session.State != model.SessionBlip {
			t.Fatalf("state = %s, want blip", ended.Session.State)
		}

		h.clk.Advance(5 * time.Second)
		h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "late-blip", At: h.clk.Now()})
		corr := h.nextEvent()
		if corr.Kind != model.SessionCorrected || corr.Session.ID != ended.Session.ID || corr.Session.State != model.SessionSent || corr.Session.Reason != model.ReasonLateMessage {
			t.Fatalf("unexpected blip correction: %+v", corr)
		}
	})

	t.Run("not_corrected_after_window_expires", func(t *testing.T) {
		h := newHarness(t, timing)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(3 * time.Second)
		h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: h.clk.Now()})
		_ = h.nextEvent()
		h.clk.Advance(6 * time.Second)
		_ = h.nextEvent() // abandoned

		h.advanceAndFlush(20*time.Second + time.Millisecond)
		h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "too-late", At: h.clk.Now()})
		h.assertNoEvent()
	})
}

func TestDisconnectedClosesAllOpen(t *testing.T) {
	h := newHarness(t, model.DefaultTiming())

	// Alice is composing.
	h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
	evA := h.nextEvent()

	// Bob starts 2s later and pauses 3s after that.
	h.clk.Advance(2 * time.Second)
	h.eng.Typing(model.TypingSignal{Identity: dmBob, State: model.StateComposing, At: h.clk.Now()})
	evB := h.nextEvent()
	h.clk.Advance(3 * time.Second)
	h.eng.Typing(model.TypingSignal{Identity: dmBob, State: model.StatePaused, At: h.clk.Now()})
	_ = h.nextEvent()

	if len(h.eng.Snapshot()) != 2 {
		t.Fatalf("expected 2 open sessions before disconnect")
	}

	h.clk.Advance(1 * time.Second)
	discAt := h.clk.Now()
	h.eng.Disconnected()

	closed := map[string]model.Session{}
	for range 2 {
		ev := h.nextEvent()
		if ev.Kind != model.SessionEnded {
			t.Fatalf("kind = %v, want SessionEnded", ev.Kind)
		}
		closed[ev.Session.ID] = ev.Session
	}

	for _, id := range []string{evA.Session.ID, evB.Session.ID} {
		s, ok := closed[id]
		if !ok {
			t.Fatalf("missing closed session %s", id)
		}
		if s.State != model.SessionUnknown || s.Reason != model.ReasonDisconnect {
			t.Fatalf("session %s: state=%s reason=%s, want unknown/disconnect", id, s.State, s.Reason)
		}
		if s.EndedAt == nil || !s.EndedAt.Equal(discAt) {
			t.Fatalf("session %s: EndedAt=%v, want %v", id, s.EndedAt, discAt)
		}
	}

	if snap := h.eng.Snapshot(); len(snap) != 0 {
		t.Fatalf("Snapshot after disconnect = %+v, want empty", snap)
	}
	// Late message after unknown/disconnect must NOT emit SessionCorrected.
	h.eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "m-after-disc", At: h.clk.Now()})
	h.assertNoEvent()
}

func TestIndependentKeysIsolation(t *testing.T) {
	h := newHarness(t, model.DefaultTiming())

	// Same group, two different senders + Alice in DM simultaneously.
	h.eng.Typing(model.TypingSignal{Identity: grpAlice, State: model.StateComposing, At: h.clk.Now()})
	s1 := h.nextEvent().Session
	h.eng.Typing(model.TypingSignal{Identity: grpBob, State: model.StateComposing, Media: model.MediaAudio, At: h.clk.Now()})
	s2 := h.nextEvent().Session
	h.eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: h.clk.Now()})
	s3 := h.nextEvent().Session

	if len(h.eng.Snapshot()) != 3 {
		t.Fatalf("expected 3 independent open sessions")
	}

	// Bob sends message in group: only s2 closes.
	h.clk.Advance(4 * time.Second)
	h.eng.Message(model.MessageSignal{Identity: grpBob, MessageID: "m-bob", At: h.clk.Now()})
	endBob := h.nextEvent()
	if endBob.Session.ID != s2.ID || endBob.Session.State != model.SessionSent {
		t.Fatalf("expected grpBob (%s) to end as sent, got %+v", s2.ID, endBob)
	}

	// Alice pauses in group; DM Alice stays composing.
	h.eng.Typing(model.TypingSignal{Identity: grpAlice, State: model.StatePaused, At: h.clk.Now()})
	updGrpAlice := h.nextEvent()
	if updGrpAlice.Session.ID != s1.ID || updGrpAlice.Session.State != model.SessionPaused {
		t.Fatalf("expected grpAlice (%s) paused, got %+v", s1.ID, updGrpAlice)
	}

	// Grace expires for grpAlice; dmAlice still open.
	h.clk.Advance(6 * time.Second)
	endGrpAlice := h.nextEvent()
	if endGrpAlice.Session.ID != s1.ID || endGrpAlice.Session.State != model.SessionAbandoned {
		t.Fatalf("expected grpAlice (%s) abandoned, got %+v", s1.ID, endGrpAlice)
	}

	snap := h.eng.Snapshot()
	if len(snap) != 1 || snap[0].ID != s3.ID || snap[0].State != model.SessionComposing {
		t.Fatalf("expected only dmAlice (%s) composing, got %+v", s3.ID, snap)
	}
}

// unstoppableClock wraps clocktest.Fake with timers whose Stop() always fails
// and never cancels the callback. This verifies that stale timer callbacks are
// rejected by the engine's generation counter.
type unstoppableClock struct {
	*clocktest.Fake
}

type unstoppableTimer struct{}

func (unstoppableTimer) Stop() bool { return false }

func (u unstoppableClock) AfterFunc(d time.Duration, fn func()) engine.Timer {
	u.Fake.AfterFunc(d, fn)
	return unstoppableTimer{}
}

func TestStaleTimerDoesNotCloseNewSession(t *testing.T) {
	fake := clocktest.NewFake(baseTime)
	clk := unstoppableClock{Fake: fake}

	seq := 0
	eng := engine.New(clk, model.DefaultTiming(), func(time.Time) string {
		seq++
		return fmt.Sprintf("sess-%03d", seq)
	})
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() { done <- eng.Run(ctx) }()
	t.Cleanup(func() {
		cancel()
		<-done
	})

	readEv := func() model.EngineEvent {
		t.Helper()
		select {
		case ev := <-eng.Events():
			return ev
		case <-time.After(2 * time.Second):
			t.Fatal("timeout waiting for event")
			return model.EngineEvent{}
		}
	}

	// Session 1 starts (unstoppable expire timer scheduled at t=25s).
	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: fake.Now()})
	s1 := readEv().Session

	// Session 1 pauses at t=5s (unstoppable grace timer scheduled at t=11s).
	fake.Advance(5 * time.Second)
	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: fake.Now()})
	_ = readEv()

	// Session 1 closes via message at t=7s.
	fake.Advance(2 * time.Second)
	eng.Message(model.MessageSignal{Identity: dmAlice, MessageID: "m1", At: fake.Now()})
	end1 := readEv()
	if end1.Session.ID != s1.ID || end1.Session.State != model.SessionSent {
		t.Fatalf("unexpected end1: %+v", end1)
	}

	// Session 2 starts at t=9s (expire at t=34s).
	fake.Advance(2 * time.Second)
	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: fake.Now()})
	s2 := readEv().Session
	if s2.ID == s1.ID {
		t.Fatal("expected distinct session ID for session 2")
	}

	// Advance past Session 1's unstoppable grace (t=11s) AND expire (t=25s), up to t=30s.
	fake.Advance(21 * time.Second)
	snap := eng.Snapshot()
	if len(snap) != 1 || snap[0].ID != s2.ID || snap[0].State != model.SessionComposing {
		t.Fatalf("stale timer corrupted session 2! Snapshot=%+v", snap)
	}
	select {
	case ev := <-eng.Events():
		t.Fatalf("unexpected event from stale timer: %+v", ev)
	default:
	}

	// Now advance 4s to t=34s: Session 2's own timer fires cleanly.
	fake.Advance(4 * time.Second)
	end2 := readEv()
	if end2.Session.ID != s2.ID || end2.Kind != model.SessionEnded {
		t.Fatalf("expected session 2 to end on its own timer, got %+v", end2)
	}
}

func TestSetTimingAndDefaultULID(t *testing.T) {
	clk := clocktest.NewFake(baseTime)
	// Pass nil IDFunc and zero Timing to test defaults.
	eng := engine.New(clk, model.Timing{}, nil)
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() { done <- eng.Run(ctx) }()
	t.Cleanup(func() {
		cancel()
		<-done
	})

	eng.SetTiming(model.Timing{
		ExpireAfterMs:       5000,
		SendGraceMs:         2000,
		MinGhostTypingMs:    500,
		LateMessageWindowMs: 3000,
	})

	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: clk.Now()})
	ev1 := <-eng.Events()
	if _, err := ulid.ParseStrict(ev1.Session.ID); err != nil {
		t.Fatalf("default ID %q is not a valid ULID: %v", ev1.Session.ID, err)
	}

	clk.Advance(1 * time.Second)
	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StatePaused, At: clk.Now()})
	<-eng.Events()

	// New SendGrace is 2s -> should close as abandoned (typedMs=1000 >= 500).
	clk.Advance(2 * time.Second)
	end := <-eng.Events()
	if end.Kind != model.SessionEnded || end.Session.State != model.SessionAbandoned {
		t.Fatalf("unexpected end under updated timing: %+v", end)
	}

	// Second session ULID should be lexicographically greater than first.
	clk.Advance(10 * time.Millisecond)
	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: clk.Now()})
	ev2 := <-eng.Events()
	if ev2.Session.ID <= ev1.Session.ID {
		t.Fatalf("ULID not sortable: %s <= %s", ev2.Session.ID, ev1.Session.ID)
	}
}

func TestRunCancelLeavesOpenSessionsAndUnblocks(t *testing.T) {
	clk := clocktest.NewFake(baseTime)
	eng := engine.New(clk, model.DefaultTiming(), nil)
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() { done <- eng.Run(ctx) }()

	eng.Typing(model.TypingSignal{Identity: dmAlice, State: model.StateComposing, At: clk.Now()})
	<-eng.Events()

	cancel()
	if err := <-done; err != context.Canceled {
		t.Fatalf("Run returned %v, want context.Canceled", err)
	}

	// No SessionEnded should have been emitted on ctx cancel.
	select {
	case ev := <-eng.Events():
		t.Fatalf("unexpected event on ctx cancel: %+v", ev)
	default:
	}

	// Snapshot after Run exits must not block.
	if snap := eng.Snapshot(); snap != nil {
		t.Fatalf("Snapshot after Run exit = %+v, want nil", snap)
	}
}

func TestConcurrentProducersRace(t *testing.T) {
	h := newHarness(t, model.DefaultTiming())

	var wg sync.WaitGroup
	for i := range 6 {
		wg.Add(1)
		go func(idx int) {
			defer wg.Done()
			id := model.Identity{
				ChatID:   fmt.Sprintf("user-%d@s.whatsapp.net", idx),
				SenderID: fmt.Sprintf("user-%d@s.whatsapp.net", idx),
			}
			h.eng.Typing(model.TypingSignal{Identity: id, State: model.StateComposing, At: baseTime})
			_ = h.eng.Snapshot()
			h.eng.Typing(model.TypingSignal{Identity: id, State: model.StatePaused, At: baseTime.Add(2 * time.Second)})
			h.eng.Message(model.MessageSignal{Identity: id, MessageID: "m", At: baseTime.Add(3 * time.Second)})
		}(i)
	}
	wg.Wait()
	_ = h.eng.Snapshot()

	// Drain all 6*3 = 18 events.
	for range 18 {
		_ = h.nextEvent()
	}
	if len(h.eng.Snapshot()) != 0 {
		t.Fatal("expected all sessions closed")
	}
}

func TestEventsBackpressureAndCancel(t *testing.T) {
	clk := clocktest.NewFake(baseTime)
	eng := engine.New(clk, model.DefaultTiming(), nil)
	ctx, cancel := context.WithCancel(context.Background())
	done := make(chan error, 1)
	go func() { done <- eng.Run(ctx) }()

	// Fill the 256-event output buffer plus extra events so emit blocks without dropping.
	const total = 260
	for i := range total {
		id := model.Identity{
			ChatID:   fmt.Sprintf("bp-%d@s.whatsapp.net", i),
			SenderID: fmt.Sprintf("bp-%d@s.whatsapp.net", i),
		}
		eng.Typing(model.TypingSignal{Identity: id, State: model.StateComposing, At: baseTime})
	}

	// Read 4 events to verify blocked events still arrive in order without loss.
	for range 4 {
		select {
		case <-eng.Events():
		case <-time.After(2 * time.Second):
			t.Fatal("timed out draining events")
		}
	}

	// Fill again and ensure ctx cancel unblocks Run even when Events() is full.
	for i := range 10 {
		id := model.Identity{
			ChatID:   fmt.Sprintf("bp-extra-%d@s.whatsapp.net", i),
			SenderID: fmt.Sprintf("bp-extra-%d@s.whatsapp.net", i),
		}
		eng.Typing(model.TypingSignal{Identity: id, State: model.StateComposing, At: baseTime})
	}

	cancel()
	select {
	case err := <-done:
		if err != context.Canceled {
			t.Fatalf("Run returned %v, want context.Canceled", err)
		}
	case <-time.After(2 * time.Second):
		t.Fatal("Run did not exit on ctx cancel while Events() was full")
	}
}

func TestSystemClockSmoke(t *testing.T) {
	c := engine.SystemClock()
	if c.Now().IsZero() {
		t.Fatal("SystemClock().Now() returned zero time")
	}
	tm := c.AfterFunc(time.Hour, func() {})
	if !tm.Stop() {
		t.Fatal("expected Stop() to cancel 1h timer")
	}
}
