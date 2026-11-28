// Package model holds the shared, dependency-free types that every core
// package and the JSON-RPC API agree on. See docs/ARCHITECTURE.md §4–§9.
//
// JSON field names are the wire contract with the Kotlin UI: do not rename.
package model

import "time"

// ---------- Normalized WhatsApp signals (wa -> engine) ----------

// Identity is the canonical address of a typing source.
type Identity struct {
	ChatID   string `json:"chatId"`   // DM: contact PN JID; group: "...@g.us"
	SenderID string `json:"senderId"` // PN JID preferred, LID when unresolvable
	IsGroup  bool   `json:"isGroup"`
}

// Key returns the engine/notification key for this identity.
func (i Identity) Key() string { return i.ChatID + "|" + i.SenderID }

// Chat presence states.
const (
	StateComposing = "composing"
	StatePaused    = "paused"
)

// Media values.
const (
	MediaText  = ""
	MediaAudio = "audio"
	MediaMixed = "mixed"
)

// TypingSignal is one <chatstate> received from WhatsApp.
type TypingSignal struct {
	Identity
	State string // StateComposing | StatePaused
	Media string // MediaText | MediaAudio
	At    time.Time
}

// MessageSignal is a real content message received from Sender in Chat.
type MessageSignal struct {
	Identity
	MessageID string
	At        time.Time
}

// ---------- Typing sessions ----------

// Session states.
const (
	SessionComposing = "composing"
	SessionPaused    = "paused"
	SessionSent      = "sent"
	SessionAbandoned = "abandoned"
	SessionBlip      = "blip"
	SessionUnknown   = "unknown"
)

// Session end reasons.
const (
	ReasonNone        = ""
	ReasonPaused      = "paused"
	ReasonTimeout     = "timeout"
	ReasonDisconnect  = "disconnect"
	ReasonLateMessage = "late_message"
)

// Session is one typing episode of SenderID in ChatID. Times are wall-clock;
// the API layer serialises them as Unix milliseconds (see api.SessionDTO).
type Session struct {
	ID           string
	ChatID       string
	SenderID     string
	IsGroup      bool
	Media        string
	StartedAt    time.Time
	LastSignalAt time.Time
	PausedAt     *time.Time
	EndedAt      *time.Time
	Signals      int
	TypedMs      int64
	State        string
	Reason       string
	Notified     bool
}

// Open reports whether the session is still live.
func (s Session) Open() bool { return s.State == SessionComposing || s.State == SessionPaused }

// Identity returns the session's identity.
func (s Session) Identity() Identity {
	return Identity{ChatID: s.ChatID, SenderID: s.SenderID, IsGroup: s.IsGroup}
}

// EngineEventKind enumerates engine outputs.
type EngineEventKind int

const (
	TypingStarted EngineEventKind = iota + 1
	TypingUpdated
	SessionEnded
	SessionCorrected
)

func (k EngineEventKind) String() string {
	switch k {
	case TypingStarted:
		return "typing_started"
	case TypingUpdated:
		return "typing_updated"
	case SessionEnded:
		return "session_ended"
	case SessionCorrected:
		return "session_corrected"
	}
	return "unknown"
}

// EngineEvent is emitted by the engine; Session is a full copy.
type EngineEvent struct {
	Kind    EngineEventKind
	Session Session
}

// Timing configures the engine (ARCHITECTURE §5.3).
type Timing struct {
	ExpireAfterMs       int64 `json:"expireAfterMs"`
	SendGraceMs         int64 `json:"sendGraceMs"`
	MinGhostTypingMs    int64 `json:"minGhostTypingMs"`
	LateMessageWindowMs int64 `json:"lateMessageWindowMs"`
}

// DefaultTiming returns the documented defaults.
func DefaultTiming() Timing {
	return Timing{ExpireAfterMs: 25000, SendGraceMs: 6000, MinGhostTypingMs: 1500, LateMessageWindowMs: 20000}
}

// ---------- Rules & settings ----------

// Notification modes.
const (
	ModeAll   = "all"
	ModeGhost = "ghost"
	ModeLog   = "log"
	ModeOff   = "off"
)

// Rule targets a contact, a group, or a participant inside a group.
type Rule struct {
	ID        string `json:"id,omitempty"`
	GroupID   string `json:"groupId"`
	ContactID string `json:"contactId"`
	Mode      string `json:"mode"`
	VIP       bool   `json:"vip"`
	UpdatedAt int64  `json:"updatedAt,omitempty"`
}

// QuietHours is a daily window; End may be before Start (crosses midnight).
// Days uses 1=Monday … 7=Sunday and refers to the day the window starts.
type QuietHours struct {
	Enabled bool   `json:"enabled"`
	Start   string `json:"start"` // "HH:MM"
	End     string `json:"end"`   // "HH:MM"
	Days    []int  `json:"days"`
}

// Settings are user preferences persisted as JSON values.
type Settings struct {
	DefaultDmMode             string     `json:"defaultDmMode"`
	DefaultGroupMode          string     `json:"defaultGroupMode"`
	ContactRulesApplyInGroups bool       `json:"contactRulesApplyInGroups"`
	QuietHours                QuietHours `json:"quietHours"`
	PausedUntil               int64      `json:"pausedUntil"`
	RateLimitPer10Min         int        `json:"rateLimitPer10Min"`
	NotifyAudio               bool       `json:"notifyAudio"`
	Timing                    Timing     `json:"timing"`
	RetentionDays             int        `json:"retentionDays"` // 0 = unlimited
	Sound                     bool       `json:"sound"`
	Autostart                 bool       `json:"autostart"`
	Language                  string     `json:"language"`
}

// DefaultSettings returns the documented defaults.
func DefaultSettings() Settings {
	return Settings{
		DefaultDmMode:             ModeAll,
		DefaultGroupMode:          ModeGhost,
		ContactRulesApplyInGroups: false,
		QuietHours:                QuietHours{Enabled: false, Start: "00:00", End: "08:00", Days: []int{1, 2, 3, 4, 5, 6, 7}},
		RateLimitPer10Min:         6,
		NotifyAudio:               true,
		Timing:                    DefaultTiming(),
		RetentionDays:             180,
		Sound:                     true,
		Autostart:                 true,
		Language:                  "tr",
	}
}

// Decision is the result of rule resolution for one session event.
type Decision struct {
	Record       bool   // persist the session at all
	NotifyTyping bool   // show "is typing" notification
	NotifyGhost  bool   // show "typed but didn't send" notification
	Mode         string // effective mode
	VIP          bool
	SuppressedBy string // "", "paused", "quiet_hours", "rate_limit", "audio_disabled"
}

// ---------- Contacts ----------

// Contact is a person or group known to the app.
type Contact struct {
	ID          string `json:"id"`
	LID         string `json:"lid,omitempty"`
	Name        string `json:"name"` // address-book saved name only ("" = not saved); groups: group name
	PushName    string `json:"pushName,omitempty"`
	Phone       string `json:"phone,omitempty"` // digits only
	IsSaved     bool   `json:"isSaved"`
	IsGroup     bool   `json:"isGroup"`
	MemberCount int    `json:"memberCount,omitempty"`
	GhostCount  int    `json:"ghostCount"`
	Mode        string `json:"mode,omitempty"`
	VIP         bool   `json:"vip"`
	UpdatedAt   int64  `json:"updatedAt,omitempty"`
}

// ---------- Notifications ----------

// Notification kinds.
const (
	KindTyping = "typing"
	KindGhost  = "ghost"
	KindHealth = "health"
)

// HealthKey is the notification key for connection health alerts.
const HealthKey = "health"

// Notification is platform-neutral; Key groups updates/dismissals.
type Notification struct {
	Key      string `json:"key"`
	Kind     string `json:"kind"`
	Title    string `json:"title"`
	Body     string `json:"body"`
	ChatID   string `json:"chatId,omitempty"`
	SenderID string `json:"senderId,omitempty"`
	Media    string `json:"media,omitempty"`
	Silent   bool   `json:"silent"`
}

// ---------- Connection status ----------

// Connection states.
const (
	ConnUnpaired     = "unpaired"
	ConnPairing      = "pairing"
	ConnConnecting   = "connecting"
	ConnConnected    = "connected"
	ConnDisconnected = "disconnected"
	ConnLoggedOut    = "logged_out"
)

// Me describes the linked account.
type Me struct {
	JID   string `json:"jid"`
	Name  string `json:"name"`
	Phone string `json:"phone"`
}

// Status is the core's connection status.
type Status struct {
	Conn      string `json:"conn"`
	Me        *Me    `json:"me,omitempty"`
	Since     int64  `json:"since"`
	LastError string `json:"lastError,omitempty"`
	Online    bool   `json:"online"`
	Version   string `json:"version"`
	Platform  string `json:"platform"`
}
