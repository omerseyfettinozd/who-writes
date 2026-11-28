package model

import (
	"strconv"
	"strings"
	"unicode"
)

// Display strings of the identity rule (docs/DESIGN.md v2.1 §B).
const (
	NotSavedLabel   = "Rehberde kayıtlı değil"
	HiddenNumber    = "Gizli numara"
	NumberHidden    = "Numara gizli"
	pushNamePrefix  = "~ "
	unknownGroupFmt = "Grup"
)

// CleanPushName trims a WhatsApp push name and returns "" when it carries no
// information: empty, whitespace, ".", "..", "-", "_" or anything without a
// letter, digit or emoji.
func CleanPushName(s string) string {
	s = strings.TrimSpace(s)
	if s == "" {
		return ""
	}
	for _, r := range s {
		if unicode.IsLetter(r) || unicode.IsDigit(r) || unicode.Is(unicode.So, r) || r >= 0x1F000 {
			return s
		}
	}
	return ""
}

// IDUser returns the user part of a JID ("905…" of "905…:12@s.whatsapp.net").
func IDUser(jid string) string {
	user := jid
	if at := strings.IndexByte(user, '@'); at >= 0 {
		user = user[:at]
	}
	if colon := strings.IndexByte(user, ':'); colon >= 0 {
		user = user[:colon]
	}
	return user
}

// IsLIDID reports whether id is a LID JID.
func IsLIDID(id string) bool { return strings.HasSuffix(id, "@lid") }

// IsGroupID reports whether id is a group JID.
func IsGroupID(id string) bool { return strings.HasSuffix(id, "@g.us") }

// PhoneDigits returns the digits of a phone-number JID, or "" for LIDs, groups
// and non-numeric users.
func PhoneDigits(jid string) string {
	if jid == "" || IsLIDID(jid) || IsGroupID(jid) {
		return ""
	}
	user := IDUser(jid)
	if user == "" {
		return ""
	}
	for i := 0; i < len(user); i++ {
		if user[i] < '0' || user[i] > '9' {
			return ""
		}
	}
	return user
}

// FormatPhone formats a phone-number JID: Turkish 12-digit numbers as
// "+90 5xx xxx xx xx", others as "+<digits>". Returns "" when jid has no phone.
func FormatPhone(jid string) string {
	user := PhoneDigits(jid)
	if user == "" {
		return ""
	}
	if len(user) == 12 && strings.HasPrefix(user, "90") {
		return "+90 " + user[2:5] + " " + user[5:8] + " " + user[8:10] + " " + user[10:12]
	}
	return "+" + user
}

// Display is the single-source title/subtitle of a person or group.
type Display struct {
	Title    string
	Subtitle string
	IsSaved  bool
}

// Describe applies the DESIGN v2.1 §B identity rule.
//
//	group                 -> (name, "{n} üye")
//	saved                 -> (savedName, phone)
//	unsaved + pushName    -> ("~ pushName", phone + " · Rehberde kayıtlı değil")
//	unsaved, phone only   -> (phone, "Rehberde kayıtlı değil")
//	LID                   -> ("~ pushName" | "Gizli numara", "Numara gizli")
//
// A saved name on a LID keeps the saved name as title with "Numara gizli".
func Describe(id string, isGroup bool, savedName, pushName string, memberCount int) Display {
	savedName = strings.TrimSpace(savedName)
	pushName = CleanPushName(pushName)

	if isGroup || IsGroupID(id) {
		title := savedName
		if title == "" || title == id {
			title = unknownGroupFmt
		}
		sub := unknownGroupFmt
		if memberCount > 0 {
			sub = strconv.Itoa(memberCount) + " üye"
		}
		return Display{Title: title, Subtitle: sub, IsSaved: savedName != "" && savedName != id}
	}

	phone := FormatPhone(id)
	if IsLIDID(id) {
		switch {
		case savedName != "":
			return Display{Title: savedName, Subtitle: NumberHidden, IsSaved: true}
		case pushName != "":
			return Display{Title: pushNamePrefix + pushName, Subtitle: NumberHidden}
		default:
			return Display{Title: HiddenNumber, Subtitle: NumberHidden}
		}
	}
	if phone == "" { // unusual id: show its user part
		phone = IDUser(id)
		if phone == "" {
			phone = id
		}
	}
	switch {
	case savedName != "":
		return Display{Title: savedName, Subtitle: phone, IsSaved: true}
	case pushName != "":
		return Display{Title: pushNamePrefix + pushName, Subtitle: phone + " · " + NotSavedLabel}
	default:
		return Display{Title: phone, Subtitle: NotSavedLabel}
	}
}

// ---------- v2.1 API shapes (ARCHITECTURE §9.4) ----------

// ChatSummary is one row of chats.list.
type ChatSummary struct {
	ID              string `json:"id"`
	IsGroup         bool   `json:"isGroup"`
	Title           string `json:"title"`
	Subtitle        string `json:"subtitle"`
	SavedName       string `json:"savedName,omitempty"`
	PushName        string `json:"pushName,omitempty"`
	Phone           string `json:"phone,omitempty"`
	IsSaved         bool   `json:"isSaved"`
	MemberCount     int    `json:"memberCount,omitempty"`
	LastActivityAt  *int64 `json:"lastActivityAt,omitempty"`
	LastState       string `json:"lastState,omitempty"`
	LastSenderTitle string `json:"lastSenderTitle,omitempty"`
	LastTypedMs     *int64 `json:"lastTypedMs,omitempty"`
	Ghost           int    `json:"ghost"`
	Sent            int    `json:"sent"`
	Audio           int    `json:"audio"`
	Total           int    `json:"total"`
	Mode            string `json:"mode,omitempty"`
	VIP             bool   `json:"vip"`
}

// MemberStat is one group member in groups.pulse.
type MemberStat struct {
	ID             string `json:"id"`
	Title          string `json:"title"`
	Subtitle       string `json:"subtitle"`
	IsSaved        bool   `json:"isSaved"`
	Ghost          int    `json:"ghost"`
	Sent           int    `json:"sent"`
	Audio          int    `json:"audio"`
	Total          int    `json:"total"`
	LastActivityAt *int64 `json:"lastActivityAt,omitempty"`
	Mode           string `json:"mode,omitempty"`
}

// Busiest is the busiest weekday/hour cell of a heatmap (0 = Monday).
type Busiest struct {
	Day  int `json:"day"`
	Hour int `json:"hour"`
}
