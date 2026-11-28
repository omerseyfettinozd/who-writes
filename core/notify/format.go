package notify

import (
	"fmt"
	"strings"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

// Names carries resolved display names for a session. Chat is only used for groups.
type Names struct {
	Sender string
	Chat   string
	// Loc is the time zone used for clock text in ghost notifications.
	// nil falls back to time.Local.
	Loc *time.Location
}

// Format builds a platform-neutral notification for a typing or ghost session
// following docs/DESIGN.md §4. lang=="en" produces English copy; all other
// values default to Turkish.
func Format(kind string, s model.Session, names Names, lang string) model.Notification {
	en := isEnglish(lang)
	sender := names.Sender
	if sender == "" {
		sender = s.SenderID
	}
	chat := names.Chat
	if s.IsGroup && chat == "" {
		chat = s.ChatID
	}
	isGroup := s.IsGroup && chat != ""
	isAudio := s.Media == model.MediaAudio

	var title, body string
	switch kind {
	case model.KindTyping:
		title, body = formatTyping(sender, chat, isGroup, isAudio, en)
	case model.KindGhost:
		ts := s.LastSignalAt
		if s.EndedAt != nil && !s.EndedAt.IsZero() {
			ts = *s.EndedAt
		}
		loc := names.Loc
		if loc == nil {
			loc = time.Local
		}
		clock := ts.In(loc).Format("15:04")
		dur := formatDuration(s.TypedMs, en)
		title, body = formatGhost(sender, chat, isGroup, isAudio, dur, clock, en)
	default:
		title, body = formatTyping(sender, chat, isGroup, isAudio, en)
	}

	return model.Notification{
		Key:      s.Identity().Key(),
		Kind:     kind,
		Title:    title,
		Body:     body,
		ChatID:   s.ChatID,
		SenderID: s.SenderID,
		Media:    s.Media,
	}
}

// FormatHealth builds a connection health notification for disconnected or
// logged_out states following docs/DESIGN.md §4. A non-empty reason with a
// disconnected conn means no automatic reconnect will happen, so the body asks
// for manual action instead of promising a retry.
func FormatHealth(conn string, lang string, reason string) model.Notification {
	en := isEnglish(lang)
	reason = shortReason(reason)

	var title, body string
	if en {
		title = "Who Writes disconnected"
		if conn == model.ConnLoggedOut {
			body = "You need to pair again"
		} else if reason != "" {
			body = fmt.Sprintf("Disconnected: %s. Reconnect from the app.", reason)
		} else {
			body = "Trying to reconnect"
		}
	} else {
		title = "Who Writes bağlantısı koptu"
		if conn == model.ConnLoggedOut {
			body = "Yeniden eşleştirmen gerekiyor"
		} else if reason != "" {
			body = fmt.Sprintf("Bağlantı kesildi: %s. Uygulamadan yeniden bağlan.", reason)
		} else {
			body = "Yeniden bağlanmaya çalışılıyor"
		}
	}

	return model.Notification{
		Key:   model.HealthKey,
		Kind:  model.KindHealth,
		Title: title,
		Body:  body,
	}
}

func shortReason(r string) string {
	r = strings.TrimSpace(strings.ReplaceAll(r, "\n", " "))
	const max = 80
	if rs := []rune(r); len(rs) > max {
		r = string(rs[:max]) + "…"
	}
	return strings.TrimRight(r, ".")
}

func formatTyping(sender, chat string, isGroup, isAudio, en bool) (string, string) {
	if isAudio {
		if isGroup {
			title := fmt.Sprintf("🎙️ %s · %s", sender, chat)
			if en {
				return title, "Recording audio in group"
			}
			return title, "Grupta ses kaydediyor"
		}
		if en {
			return fmt.Sprintf("🎙️ %s is recording audio…", sender), ""
		}
		return fmt.Sprintf("🎙️ %s ses kaydediyor…", sender), ""
	}

	if isGroup {
		title := fmt.Sprintf("✍️ %s · %s", sender, chat)
		if en {
			return title, "Typing in group"
		}
		return title, "Grupta yazıyor"
	}

	if en {
		return fmt.Sprintf("✍️ %s is typing…", sender), "Typing to you now"
	}
	return fmt.Sprintf("✍️ %s yazıyor…", sender), "Şu an sana yazıyor"
}

func formatGhost(sender, chat string, isGroup, isAudio bool, dur, clock string, en bool) (string, string) {
	var title, detail string
	if isAudio {
		if en {
			title = fmt.Sprintf("🎙️ %s recorded audio but didn't send", sender)
			detail = fmt.Sprintf("%s recorded · %s", dur, clock)
		} else {
			title = fmt.Sprintf("🎙️ %s ses kaydetti ama göndermedi", sender)
			detail = fmt.Sprintf("%s kayıt · %s", dur, clock)
		}
	} else {
		if en {
			title = fmt.Sprintf("👀 %s typed but didn't send", sender)
			detail = fmt.Sprintf("%s typed · %s", dur, clock)
		} else {
			title = fmt.Sprintf("👀 %s yazdı ama göndermedi", sender)
			detail = fmt.Sprintf("%s yazdı · %s", dur, clock)
		}
	}

	if isGroup {
		return title, fmt.Sprintf("%s · %s", chat, detail)
	}
	return title, detail
}

func formatDuration(typedMs int64, en bool) string {
	sec := typedMs / 1000
	if sec < 0 {
		sec = 0
	}
	if sec < 60 {
		if en {
			return fmt.Sprintf("%ds", sec)
		}
		return fmt.Sprintf("%d sn", sec)
	}
	min := sec / 60
	rem := sec % 60
	if rem == 0 {
		if en {
			return fmt.Sprintf("%dm", min)
		}
		return fmt.Sprintf("%d dk", min)
	}
	if en {
		return fmt.Sprintf("%dm %ds", min, rem)
	}
	return fmt.Sprintf("%d dk %d sn", min, rem)
}

func isEnglish(lang string) bool {
	l := strings.ToLower(strings.TrimSpace(lang))
	return l == "en" || strings.HasPrefix(l, "en-") || strings.HasPrefix(l, "en_")
}
