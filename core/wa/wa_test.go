package wa

import (
	"context"
	"database/sql"
	"errors"
	"io"
	"log/slog"
	"path/filepath"
	"strings"
	"sync"
	"testing"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/proto/waE2E"
	wmstore "go.mau.fi/whatsmeow/store"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	"google.golang.org/protobuf/proto"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

type memLIDCache struct {
	mu      sync.Mutex
	lidToPN map[string]string
	puts    int
}

func newMemLIDCache() *memLIDCache {
	return &memLIDCache{lidToPN: make(map[string]string)}
}

func (m *memLIDCache) PutLIDMapping(_ context.Context, lid, pn string) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	m.lidToPN[lid] = pn
	m.puts++
	return nil
}

func (m *memLIDCache) ResolveLID(_ context.Context, lid string) (string, bool, error) {
	m.mu.Lock()
	defer m.mu.Unlock()
	pn, ok := m.lidToPN[lid]
	return pn, ok, nil
}

type fakeTimer struct {
	stopped bool
	fn      func()
}

func (ft *fakeTimer) Stop() bool {
	wasActive := !ft.stopped
	ft.stopped = true
	return wasActive
}

func (ft *fakeTimer) fire() {
	if !ft.stopped {
		ft.stopped = true
		ft.fn()
	}
}

func TestValidatePhone(t *testing.T) {
	valid := []string{
		"12345678",
		"905551234567",
		"123456789012345",
	}
	for _, p := range valid {
		if err := validatePhone(p); err != nil {
			t.Errorf("validatePhone(%q) unexpected error: %v", p, err)
		}
	}

	invalid := []string{
		"",
		"1234567",          // too short (7)
		"1234567890123456", // too long (16)
		"05551234567",      // leading 0
		"+905551234567",    // plus sign
		"90 555 123 4567",  // spaces
		"90555-123-4567",   // dashes
		"90555abc4567",     // letters
	}
	for _, p := range invalid {
		if err := validatePhone(p); !errors.Is(err, ErrInvalidPhone) {
			t.Errorf("validatePhone(%q) = %v, want ErrInvalidPhone", p, err)
		}
	}
}

func TestNormalizeJID(t *testing.T) {
	ctx := context.Background()
	pnAD := types.JID{User: "905551234567", Device: 4, RawAgent: 0, Server: types.DefaultUserServer}
	pnWant := "905551234567@s.whatsapp.net"
	lidAD := types.JID{User: "123456789012345", Device: 2, Server: types.HiddenUserServer}
	lidWant := "123456789012345@lid"

	t.Run("primary PN strips AD and caches alt LID", func(t *testing.T) {
		cache := newMemLIDCache()
		got, lid := normalizeJID(ctx, pnAD, lidAD, nil, cache)
		if got != pnWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, pnWant, lidWant)
		}
		if resolved, ok, _ := cache.ResolveLID(ctx, lidWant); !ok || resolved != pnWant {
			t.Fatalf("cache ResolveLID = (%q, %v), want (%q, true)", resolved, ok, pnWant)
		}
	})

	t.Run("primary LID falls back to alt PN and caches", func(t *testing.T) {
		cache := newMemLIDCache()
		got, lid := normalizeJID(ctx, lidAD, pnAD, nil, cache)
		if got != pnWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, pnWant, lidWant)
		}
		if cache.puts != 1 {
			t.Fatalf("expected 1 cache put, got %d", cache.puts)
		}
	})

	t.Run("primary LID resolved via whatsmeow LID store and cached", func(t *testing.T) {
		cache := newMemLIDCache()
		storeLookup := func(_ context.Context, lid types.JID) (types.JID, error) {
			if lid.String() == lidWant {
				return pnAD, nil
			}
			return types.EmptyJID, nil
		}
		got, lid := normalizeJID(ctx, lidAD, types.EmptyJID, storeLookup, cache)
		if got != pnWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, pnWant, lidWant)
		}
		if resolved, ok, _ := cache.ResolveLID(ctx, lidWant); !ok || resolved != pnWant {
			t.Fatalf("expected mapping written to LIDCache, got (%q, %v)", resolved, ok)
		}
	})

	t.Run("primary LID resolved via LIDCache when store misses", func(t *testing.T) {
		cache := newMemLIDCache()
		_ = cache.PutLIDMapping(ctx, lidWant, pnWant)
		missLookup := func(_ context.Context, _ types.JID) (types.JID, error) {
			return types.EmptyJID, nil
		}
		got, lid := normalizeJID(ctx, lidAD, types.EmptyJID, missLookup, cache)
		if got != pnWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, pnWant, lidWant)
		}
	})

	t.Run("unresolvable LID falls back to non-AD LID", func(t *testing.T) {
		cache := newMemLIDCache()
		got, lid := normalizeJID(ctx, lidAD, types.EmptyJID, nil, cache)
		if got != lidWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, lidWant, lidWant)
		}
	})

	t.Run("legacy c.us server normalized to s.whatsapp.net", func(t *testing.T) {
		legacy := types.NewJID("905551234567", types.LegacyUserServer)
		got, _ := normalizeJID(ctx, legacy, types.EmptyJID, nil, nil)
		if got != pnWant {
			t.Fatalf("got %q, want %q", got, pnWant)
		}
	})

	t.Run("hosted.lid server normalized to @lid before store lookup", func(t *testing.T) {
		cache := newMemLIDCache()
		hostedLID := types.JID{User: "123456789012345", Device: 1, Server: types.HostedLIDServer}
		var queried types.JID
		storeLookup := func(_ context.Context, lid types.JID) (types.JID, error) {
			queried = lid
			return pnAD, nil
		}
		got, lid := normalizeJID(ctx, hostedLID, types.EmptyJID, storeLookup, cache)
		if queried.Server != types.HiddenUserServer || queried.String() != lidWant {
			t.Fatalf("storeLookup received %v, want %s", queried, lidWant)
		}
		if got != pnWant || lid != lidWant {
			t.Fatalf("got (%q, %q), want (%q, %q)", got, lid, pnWant, lidWant)
		}
	})
}

func TestTypingFromEvent(t *testing.T) {
	ctx := context.Background()
	now := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	pn := types.JID{User: "905551112233", Device: 3, Server: types.DefaultUserServer}
	lid := types.JID{User: "9988776655", Server: types.HiddenUserServer}
	group := types.NewJID("120363000000001", types.GroupServer)

	t.Run("DM composing text with LID+SenderAlt PN", func(t *testing.T) {
		cache := newMemLIDCache()
		evt := &events.ChatPresence{
			MessageSource: types.MessageSource{
				Chat:      lid,
				Sender:    lid,
				SenderAlt: pn,
				IsGroup:   false,
			},
			State: types.ChatPresenceComposing,
			Media: types.ChatPresenceMediaText,
		}
		sig, ok := typingFromEvent(ctx, evt, now, nil, cache)
		if !ok {
			t.Fatal("expected signal")
		}
		wantID := "905551112233@s.whatsapp.net"
		if sig.ChatID != wantID || sig.SenderID != wantID || sig.IsGroup {
			t.Fatalf("unexpected identity: %+v", sig.Identity)
		}
		if sig.State != model.StateComposing || sig.Media != model.MediaText || !sig.At.Equal(now) {
			t.Fatalf("unexpected signal: %+v", sig)
		}
	})

	t.Run("DM recording audio", func(t *testing.T) {
		evt := &events.ChatPresence{
			MessageSource: types.MessageSource{Chat: pn, Sender: pn},
			State:         types.ChatPresenceComposing,
			Media:         types.ChatPresenceMediaAudio,
		}
		sig, ok := typingFromEvent(ctx, evt, now, nil, nil)
		if !ok || sig.Media != model.MediaAudio || sig.State != model.StateComposing {
			t.Fatalf("unexpected audio typing signal: ok=%v sig=%+v", ok, sig)
		}
	})

	t.Run("group paused resolves participant LID", func(t *testing.T) {
		cache := newMemLIDCache()
		_ = cache.PutLIDMapping(ctx, lid.String(), "905551112233@s.whatsapp.net")
		evt := &events.ChatPresence{
			MessageSource: types.MessageSource{
				Chat:    group,
				Sender:  lid,
				IsGroup: true,
			},
			State: types.ChatPresencePaused,
		}
		sig, ok := typingFromEvent(ctx, evt, now, nil, cache)
		if !ok {
			t.Fatal("expected group typing signal")
		}
		if sig.ChatID != group.String() || sig.SenderID != "905551112233@s.whatsapp.net" || !sig.IsGroup {
			t.Fatalf("unexpected group identity: %+v", sig.Identity)
		}
		if sig.State != model.StatePaused {
			t.Fatalf("got state %q, want paused", sig.State)
		}
	})

	t.Run("ignored sources", func(t *testing.T) {
		cases := []*events.ChatPresence{
			nil,
			{MessageSource: types.MessageSource{Chat: pn, Sender: pn, IsFromMe: true}, State: types.ChatPresenceComposing},
			{MessageSource: types.MessageSource{Chat: types.StatusBroadcastJID, Sender: pn}, State: types.ChatPresenceComposing},
			{MessageSource: types.MessageSource{Chat: types.NewJID("12345", types.NewsletterServer), Sender: pn}, State: types.ChatPresenceComposing},
			{MessageSource: types.MessageSource{Chat: types.NewJID("12345", types.BroadcastServer), Sender: pn}, State: types.ChatPresenceComposing},
			{MessageSource: types.MessageSource{Chat: pn, Sender: pn}, State: types.ChatPresence("unknown")},
		}
		for i, evt := range cases {
			if _, ok := typingFromEvent(ctx, evt, now, nil, nil); ok {
				t.Errorf("case %d should have been ignored", i)
			}
		}
	})
}

func TestIsContentMessage(t *testing.T) {
	contentCases := []struct {
		name string
		msg  *waE2E.Message
	}{
		{"conversation", &waE2E.Message{Conversation: proto.String("merhaba")}},
		{"extended text", &waE2E.Message{ExtendedTextMessage: &waE2E.ExtendedTextMessage{Text: proto.String("link")}}},
		{"image", &waE2E.Message{ImageMessage: &waE2E.ImageMessage{}}},
		{"video", &waE2E.Message{VideoMessage: &waE2E.VideoMessage{}}},
		{"audio", &waE2E.Message{AudioMessage: &waE2E.AudioMessage{}}},
		{"document", &waE2E.Message{DocumentMessage: &waE2E.DocumentMessage{}}},
		{"sticker", &waE2E.Message{StickerMessage: &waE2E.StickerMessage{}}},
		{"ptv video note", &waE2E.Message{PtvMessage: &waE2E.VideoMessage{}}},
		{"location", &waE2E.Message{LocationMessage: &waE2E.LocationMessage{}}},
		{"live location", &waE2E.Message{LiveLocationMessage: &waE2E.LiveLocationMessage{}}},
		{"contact", &waE2E.Message{ContactMessage: &waE2E.ContactMessage{}}},
		{"contacts array", &waE2E.Message{ContactsArrayMessage: &waE2E.ContactsArrayMessage{}}},
		{"poll creation", &waE2E.Message{PollCreationMessage: &waE2E.PollCreationMessage{}}},
		{"poll creation v3", &waE2E.Message{PollCreationMessageV3: &waE2E.PollCreationMessage{}}},
		{"event", &waE2E.Message{EventMessage: &waE2E.EventMessage{}}},
		{"ephemeral wrapped text", &waE2E.Message{
			EphemeralMessage: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{Conversation: proto.String("disappearing")},
			},
		}},
		{"view once v2 wrapped image", &waE2E.Message{
			ViewOnceMessageV2: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{ImageMessage: &waE2E.ImageMessage{}},
			},
		}},
		{"nested ephemeral + view once v2 extension audio", &waE2E.Message{
			EphemeralMessage: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{
					ViewOnceMessageV2Extension: &waE2E.FutureProofMessage{
						Message: &waE2E.Message{AudioMessage: &waE2E.AudioMessage{}},
					},
				},
			},
		}},
		{"document with caption wrapper", &waE2E.Message{
			DocumentWithCaptionMessage: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{DocumentMessage: &waE2E.DocumentMessage{}},
			},
		}},
		{"senderKeyDistribution + real conversation", &waE2E.Message{
			SenderKeyDistributionMessage: &waE2E.SenderKeyDistributionMessage{GroupID: proto.String("g@g.us")},
			Conversation:                 proto.String("ilk grup mesaji"),
		}},
	}

	for _, tc := range contentCases {
		if !isContentMessage(tc.msg) {
			t.Errorf("isContentMessage(%s) = false, want true", tc.name)
		}
	}

	nonContentCases := []struct {
		name string
		msg  *waE2E.Message
	}{
		{"nil", nil},
		{"empty", &waE2E.Message{}},
		{"empty conversation", &waE2E.Message{Conversation: proto.String("")}},
		{"reaction", &waE2E.Message{ReactionMessage: &waE2E.ReactionMessage{Text: proto.String("👍")}}},
		{"enc reaction", &waE2E.Message{EncReactionMessage: &waE2E.EncReactionMessage{}}},
		{"protocol revoke", &waE2E.Message{ProtocolMessage: &waE2E.ProtocolMessage{Type: waE2E.ProtocolMessage_REVOKE.Enum()}}},
		{"protocol ephemeral setting", &waE2E.Message{ProtocolMessage: &waE2E.ProtocolMessage{Type: waE2E.ProtocolMessage_EPHEMERAL_SETTING.Enum()}}},
		{"protocol edit", &waE2E.Message{ProtocolMessage: &waE2E.ProtocolMessage{Type: waE2E.ProtocolMessage_MESSAGE_EDIT.Enum()}}},
		{"edited wrapper", &waE2E.Message{
			EditedMessage: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{Conversation: proto.String("edited")},
			},
		}},
		{"poll update", &waE2E.Message{PollUpdateMessage: &waE2E.PollUpdateMessage{}}},
		{"keep in chat", &waE2E.Message{KeepInChatMessage: &waE2E.KeepInChatMessage{}}},
		{"pin in chat", &waE2E.Message{PinInChatMessage: &waE2E.PinInChatMessage{}}},
		{"senderKeyDistribution only", &waE2E.Message{SenderKeyDistributionMessage: &waE2E.SenderKeyDistributionMessage{}}},
		{"fast ratchet senderKeyDistribution only", &waE2E.Message{FastRatchetKeySenderKeyDistributionMessage: &waE2E.SenderKeyDistributionMessage{}}},
		{"context info only", &waE2E.Message{MessageContextInfo: &waE2E.MessageContextInfo{}}},
		{"ephemeral wrapped reaction", &waE2E.Message{
			EphemeralMessage: &waE2E.FutureProofMessage{
				Message: &waE2E.Message{ReactionMessage: &waE2E.ReactionMessage{}},
			},
		}},
		{"call", &waE2E.Message{Call: &waE2E.Call{}}},
	}

	for _, tc := range nonContentCases {
		if isContentMessage(tc.msg) {
			t.Errorf("isContentMessage(%s) = true, want false", tc.name)
		}
	}
}

func TestMessageFromEvent(t *testing.T) {
	ctx := context.Background()
	ts := time.Date(2026, 11, 28, 12, 10, 0, 0, time.UTC) // server time, must be ignored
	fallback := time.Date(2026, 11, 28, 12, 11, 0, 0, time.UTC)
	pn := types.NewJID("905559998877", types.DefaultUserServer)
	group := types.NewJID("120363000000002", types.GroupServer)

	t.Run("valid DM text message", func(t *testing.T) {
		evt := &events.Message{
			Info: types.MessageInfo{
				MessageSource: types.MessageSource{Chat: pn, Sender: pn},
				ID:            "MSG-1",
				Timestamp:     ts,
			},
			Message: &waE2E.Message{Conversation: proto.String("selam")},
		}
		sig, ok := messageFromEvent(ctx, evt, fallback, nil, nil)
		if !ok {
			t.Fatal("expected message signal")
		}
		if sig.ChatID != pn.String() || sig.SenderID != pn.String() || sig.IsGroup {
			t.Fatalf("unexpected identity: %+v", sig.Identity)
		}
		if sig.MessageID != "MSG-1" || !sig.At.Equal(fallback) {
			t.Fatalf("unexpected signal: %+v", sig)
		}
	})

	t.Run("message uses local receive time", func(t *testing.T) {
		evt := &events.Message{
			Info: types.MessageInfo{
				MessageSource: types.MessageSource{Chat: group, Sender: pn, IsGroup: true},
				ID:            "MSG-2",
			},
			RawMessage: &waE2E.Message{
				ViewOnceMessage: &waE2E.FutureProofMessage{
					Message: &waE2E.Message{ImageMessage: &waE2E.ImageMessage{}},
				},
			},
		}
		sig, ok := messageFromEvent(ctx, evt, fallback, nil, nil)
		if !ok {
			t.Fatal("expected message signal from RawMessage")
		}
		if sig.ChatID != group.String() || sig.SenderID != pn.String() || !sig.IsGroup || !sig.At.Equal(fallback) {
			t.Fatalf("unexpected signal: %+v", sig)
		}
	})

	t.Run("filtered events return false", func(t *testing.T) {
		filtered := []*events.Message{
			nil,
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn, IsFromMe: true}},
				Message: &waE2E.Message{Conversation: proto.String("own")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn}, DeviceSentMeta: &types.DeviceSentMeta{DestinationJID: pn.String()}},
				Message: &waE2E.Message{Conversation: proto.String("other device")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn}, Edit: types.EditAttributeMessageEdit},
				Message: &waE2E.Message{Conversation: proto.String("edited")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn}},
				IsEdit:  true,
				Message: &waE2E.Message{Conversation: proto.String("edited flag")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: types.StatusBroadcastJID, Sender: pn}},
				Message: &waE2E.Message{Conversation: proto.String("status")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: types.NewJID("999", types.NewsletterServer), Sender: pn}},
				Message: &waE2E.Message{Conversation: proto.String("newsletter")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: types.NewJID("999", types.BroadcastServer), Sender: pn}},
				Message: &waE2E.Message{Conversation: proto.String("broadcast")},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn}},
				Message: &waE2E.Message{ReactionMessage: &waE2E.ReactionMessage{Text: proto.String("❤️")}},
			},
			{
				Info:    types.MessageInfo{MessageSource: types.MessageSource{Chat: pn, Sender: pn}},
				Message: &waE2E.Message{ProtocolMessage: &waE2E.ProtocolMessage{Type: waE2E.ProtocolMessage_REVOKE.Enum()}},
			},
		}
		for i, evt := range filtered {
			if _, ok := messageFromEvent(ctx, evt, fallback, nil, nil); ok {
				t.Errorf("filtered case %d should have been ignored", i)
			}
		}
	})
}

func TestMaskPhone(t *testing.T) {
	tests := map[string]string{
		"":                            "",
		"1234":                        "****",
		"123456":                      "12****6",
		"905551234512":                "9055******12",
		"905551234512@s.whatsapp.net": "9055******12@s.whatsapp.net",
		"120363000000001@g.us":        "1203*********01@g.us",
	}
	for in, want := range tests {
		if got := maskPhone(in); got != want {
			t.Errorf("maskPhone(%q) = %q, want %q", in, got, want)
		}
	}

	rawLog := "received chatstate from 905551234512:4@s.whatsapp.net and 15551234567@c.us"
	wantLog := "received chatstate from 9055******12@s.whatsapp.net and 1555*****67@c.us"
	if got := maskPhonesInText(rawLog); got != wantLog {
		t.Errorf("maskPhonesInText = %q, want %q", got, wantLog)
	}
}

func TestBuildSQLiteDSN(t *testing.T) {
	got := buildSQLiteDSN("/tmp/who-writes/whatsmeow.db")
	want := "file:/tmp/who-writes/whatsmeow.db?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)&_pragma=temp_store(2)"
	if got != want {
		t.Fatalf("buildSQLiteDSN = %q, want %q", got, want)
	}
}

func TestEnsureSQLite3DriverAndPragma(t *testing.T) {
	ensureSQLite3Driver()
	ensureSQLite3Driver() // idempotent

	dbPath := filepath.Join(t.TempDir(), "whatsmeow.db")
	db, err := sql.Open("sqlite3", buildSQLiteDSN(dbPath))
	if err != nil {
		t.Fatalf("sql.Open failed: %v", err)
	}
	defer func() { _ = db.Close() }()

	var fk bool
	if err := db.QueryRow("PRAGMA foreign_keys").Scan(&fk); err != nil {
		t.Fatalf("PRAGMA foreign_keys failed: %v", err)
	}
	if !fk {
		t.Fatal("expected foreign_keys pragma enabled")
	}

	var journalMode string
	if err := db.QueryRow("PRAGMA journal_mode").Scan(&journalMode); err != nil {
		t.Fatalf("PRAGMA journal_mode failed: %v", err)
	}
	if !strings.EqualFold(journalMode, "wal") {
		t.Fatalf("journal_mode = %q, want wal", journalMode)
	}
}

func TestContactHelpers(t *testing.T) {
	if got := bestContactName(types.ContactInfo{FullName: "Ali Veli", FirstName: "Ali", PushName: "aliv"}); got != "Ali Veli" {
		t.Fatalf("bestContactName full = %q", got)
	}
	if got := bestContactName(types.ContactInfo{BusinessName: "Kafe", PushName: "kafe"}); got != "Kafe" {
		t.Fatalf("bestContactName business = %q", got)
	}
	if got := bestContactName(types.ContactInfo{PushName: "sadece push"}); got != "" {
		t.Fatalf("bestContactName must not fall back to push name, got %q", got)
	}
	if got := bestContactName(types.ContactInfo{FirstName: "Ali", PushName: "aliv"}); got != "Ali" {
		t.Fatalf("bestContactName first = %q", got)
	}

	dst := model.Contact{ID: "905551234567@s.whatsapp.net", Phone: "905551234567"}
	mergeContact(&dst, model.Contact{LID: "111@lid", Name: "Mehmet", PushName: "Memo"})
	if dst.LID != "111@lid" || dst.Name != "Mehmet" || dst.PushName != "Memo" {
		t.Fatalf("unexpected merged contact: %+v", dst)
	}
}

type fakeDeviceContainer struct {
	mu     sync.Mutex
	dev    *wmstore.Device
	closed bool
}

func (f *fakeDeviceContainer) GetFirstDevice(_ context.Context) (*wmstore.Device, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if f.dev == nil {
		f.dev = &wmstore.Device{Container: f}
	}
	return f.dev, nil
}

func (f *fakeDeviceContainer) NewDevice() *wmstore.Device {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.dev = &wmstore.Device{Container: f}
	return f.dev
}

func (f *fakeDeviceContainer) Close() error {
	f.mu.Lock()
	defer f.mu.Unlock()
	f.closed = true
	return nil
}

func (f *fakeDeviceContainer) PutDevice(_ context.Context, _ *wmstore.Device) error    { return nil }
func (f *fakeDeviceContainer) DeleteDevice(_ context.Context, _ *wmstore.Device) error { return nil }

func TestClientEventsAndHealth(t *testing.T) {
	ctx := context.Background()
	discardLog := slog.New(slog.NewTextHandler(io.Discard, nil))
	lidCache := newMemLIDCache()

	now := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	var mu sync.Mutex
	var pairSuccessMe *model.Me
	var disconnectedCalls int

	container := &fakeDeviceContainer{}
	cli, err := newClientWithContainer(ctx, Config{
		Platform:   "linux",
		Version:    "2.0.0",
		Log:        discardLog,
		LIDs:       lidCache,
		DeviceName: "Who Writes",
		Handlers: Handlers{
			OnPairSuccess: func(me model.Me) {
				mu.Lock()
				cp := me
				pairSuccessMe = &cp
				mu.Unlock()
			},
			OnDisconnected: func() {
				mu.Lock()
				disconnectedCalls++
				mu.Unlock()
			},
		},
	}, discardLog, nil, container)
	if err != nil {
		t.Fatalf("newClientWithContainer failed: %v", err)
	}
	defer func() { _ = cli.Close() }()

	cli.now = func() time.Time { return now }

	// Code pairing timeout on Disconnected when unpaired and !qrActive.
	cli.setStatus(model.ConnPairing, "")
	cli.handleEvent(&events.Disconnected{})
	if st := cli.Status(); st.Conn != model.ConnUnpaired || st.LastError != "pairing timed out" {
		t.Fatalf("after code-pairing disconnect status = %+v, want unpaired with timeout", st)
	}

	// PairError transitions unpaired code pairing back to unpaired.
	cli.setStatus(model.ConnPairing, "")
	cli.handleEvent(&events.PairError{Error: errors.New("rejected")})
	if st := cli.Status(); st.Conn != model.ConnUnpaired || st.LastError != "rejected" {
		t.Fatalf("after PairError status = %+v, want unpaired with error", st)
	}

	// PairSuccess emits OnPairSuccess and caches LID -> PN.
	meJID := types.JID{User: "905551234567", Device: 2, Server: types.DefaultUserServer}
	meLID := types.JID{User: "777888999", Server: types.HiddenUserServer}
	cli.wa.Store.ID = &meJID
	cli.wa.Store.PushName = "Omer"
	cli.handleEvent(&events.PairSuccess{ID: meJID, LID: meLID})

	mu.Lock()
	gotMe := pairSuccessMe
	mu.Unlock()
	if gotMe == nil || gotMe.JID != "905551234567@s.whatsapp.net" || gotMe.Phone != "905551234567" || gotMe.Name != "Omer" {
		t.Fatalf("unexpected OnPairSuccess me: %+v", gotMe)
	}
	if resolved, ok, _ := lidCache.ResolveLID(ctx, "777888999@lid"); !ok || resolved != "905551234567@s.whatsapp.net" {
		t.Fatalf("expected PairSuccess to cache LID mapping, got (%q, %v)", resolved, ok)
	}

	// Disconnected while paired triggers health tracking and 2-minute threshold.
	cli.handleEvent(&events.Disconnected{})
	if st := cli.Status(); st.Conn != model.ConnDisconnected {
		t.Fatalf("expected disconnected, got %+v", st)
	}
	now = now.Add(119 * time.Second)
	cli.checkHealth()
	cli.mu.Lock()
	warnedBefore := cli.warnedLongDisc
	cli.mu.Unlock()
	if warnedBefore {
		t.Fatal("should not warn before 2 minutes")
	}

	now = now.Add(1 * time.Second)
	cli.checkHealth()
	cli.mu.Lock()
	warnedAfter := cli.warnedLongDisc
	cli.mu.Unlock()
	if !warnedAfter {
		t.Fatal("expected long disconnect warning at 2 minutes")
	}

	// LoggedOut deletes device, resets client, and transitions to logged_out.
	cli.handleEvent(&events.LoggedOut{OnConnect: false, Reason: events.ConnectFailureLoggedOut})
	if st := cli.Status(); st.Conn != model.ConnLoggedOut || st.Me != nil {
		t.Fatalf("after LoggedOut status = %+v", st)
	}

	mu.Lock()
	gotDisc := disconnectedCalls
	mu.Unlock()
	if gotDisc != 2 {
		t.Fatalf("expected 2 OnDisconnected calls (Disconnected + LoggedOut), got %d", gotDisc)
	}
}

func TestDebouncerDeterministic(t *testing.T) {
	var timers []*fakeTimer
	var lastDelay time.Duration
	af := func(d time.Duration, f func()) stoppableTimer {
		lastDelay = d
		ft := &fakeTimer{fn: f}
		timers = append(timers, ft)
		return ft
	}

	calls := 0
	d := newDebouncer(500*time.Millisecond, af, func() { calls++ })

	d.Trigger()
	d.Trigger()
	d.Trigger()

	if lastDelay != 500*time.Millisecond {
		t.Fatalf("delay = %v, want 500ms", lastDelay)
	}
	if len(timers) != 3 {
		t.Fatalf("expected 3 scheduled timers, got %d", len(timers))
	}
	if !timers[0].stopped || !timers[1].stopped || timers[2].stopped {
		t.Fatal("earlier timers should be stopped, latest active")
	}

	// Firing old stopped timers does nothing; firing latest invokes callback once.
	timers[0].fire()
	timers[1].fire()
	if calls != 0 {
		t.Fatalf("expected 0 calls before latest fires, got %d", calls)
	}
	timers[2].fire()
	if calls != 1 {
		t.Fatalf("expected 1 call after debounce fires, got %d", calls)
	}

	// Trigger then Stop must prevent invocation.
	d.Trigger()
	d.Stop()
	timers[3].fire()
	if calls != 1 {
		t.Fatalf("expected Stop to prevent further calls, got %d", calls)
	}
}

func TestClientLifecycleOffline(t *testing.T) {
	ctx := context.Background()
	dir := t.TempDir()
	discardLog := slog.New(slog.NewTextHandler(io.Discard, nil))

	var mu sync.Mutex
	var statuses []model.Status
	var typings []model.TypingSignal
	var messages []model.MessageSignal
	disconnectedCalls := 0
	contactsCalls := 0

	cli, err := New(ctx, Config{
		DataDir:    dir,
		Platform:   "linux",
		Version:    "2.0.0",
		Log:        discardLog,
		LIDs:       newMemLIDCache(),
		DeviceName: "Who Writes",
		Handlers: Handlers{
			OnStatus: func(s model.Status) {
				mu.Lock()
				statuses = append(statuses, s)
				mu.Unlock()
			},
			OnTyping: func(sig model.TypingSignal) {
				mu.Lock()
				typings = append(typings, sig)
				mu.Unlock()
			},
			OnMessage: func(sig model.MessageSignal) {
				mu.Lock()
				messages = append(messages, sig)
				mu.Unlock()
			},
			OnDisconnected: func() {
				mu.Lock()
				disconnectedCalls++
				mu.Unlock()
			},
			OnContactsChanged: func() {
				mu.Lock()
				contactsCalls++
				mu.Unlock()
			},
		},
	})
	if err != nil {
		t.Fatalf("New failed: %v", err)
	}
	defer func() {
		if err := cli.Close(); err != nil {
			t.Errorf("Close failed: %v", err)
		}
	}()

	// Replace debouncer with deterministic fake timer.
	var debTimer *fakeTimer
	cli.contactsDebounce.Stop()
	cli.contactsDebounce = newDebouncer(defaultContactsDebounce, func(_ time.Duration, f func()) stoppableTimer {
		debTimer = &fakeTimer{fn: f}
		return debTimer
	}, func() {
		if cli.cfg.Handlers.OnContactsChanged != nil {
			cli.cfg.Handlers.OnContactsChanged()
		}
	})

	// Verify DeviceProps OS name was configured.
	if got := wmstore.DeviceProps.GetOs(); got != "Who Writes" {
		t.Errorf("DeviceProps.Os = %q, want %q", got, "Who Writes")
	}

	// Calling ensureSQLite3Driver again must never panic.
	ensureSQLite3Driver()

	st := cli.Status()
	if st.Conn != model.ConnUnpaired || st.Platform != "linux" || st.Version != "2.0.0" || st.Online {
		t.Fatalf("unexpected initial status: %+v", st)
	}

	if err := cli.Start(ctx); err != nil {
		t.Fatalf("Start (unpaired) failed: %v", err)
	}

	// PairCode validates phone before touching network.
	if err := cli.PairCode(ctx, "invalid"); !errors.Is(err, ErrInvalidPhone) {
		t.Fatalf("PairCode(invalid) = %v, want ErrInvalidPhone", err)
	}

	// Contacts returns nil when unpaired.
	contacts, err := cli.Contacts(ctx)
	if err != nil || len(contacts) != 0 {
		t.Fatalf("Contacts (unpaired) = (%v, %v), want empty nil err", contacts, err)
	}

	// GroupParticipants rejects non-group JID.
	if _, err := cli.GroupParticipants(ctx, "905551234567@s.whatsapp.net"); err == nil {
		t.Fatal("expected error for non-group JID")
	}

	// Simulate incoming events directly through handleEvent (no network).
	pn := types.NewJID("905551234567", types.DefaultUserServer)
	cli.handleEvent(&events.ChatPresence{
		MessageSource: types.MessageSource{Chat: pn, Sender: pn},
		State:         types.ChatPresenceComposing,
	})
	cli.handleEvent(&events.Message{
		Info: types.MessageInfo{
			MessageSource: types.MessageSource{Chat: pn, Sender: pn},
			ID:            "M1",
			Timestamp:     time.Now(),
		},
		Message: &waE2E.Message{Conversation: proto.String("hi")},
	})
	cli.handleEvent(&events.Contact{JID: pn})
	cli.handleEvent(&events.PushName{JID: pn, NewPushName: "Ali"})
	if debTimer != nil {
		debTimer.fire()
	}

	cli.handleEvent(&events.KeepAliveTimeout{ErrorCount: 1, LastSuccess: time.Now()})
	cli.handleEvent(&events.KeepAliveRestored{})
	cli.handleEvent(&events.StreamReplaced{})
	if st := cli.Status(); st.Conn != model.ConnDisconnected || st.LastError == "" {
		t.Fatalf("after StreamReplaced status = %+v, want disconnected with lastError", st)
	}

	cli.handleEvent(&events.LoggedOut{OnConnect: false, Reason: events.ConnectFailureLoggedOut})
	if st := cli.Status(); st.Conn != model.ConnLoggedOut || st.Me != nil {
		t.Fatalf("after LoggedOut status = %+v, want logged_out", st)
	}

	mu.Lock()
	defer mu.Unlock()
	if len(typings) != 1 || len(messages) != 1 {
		t.Fatalf("expected 1 typing and 1 message, got %d and %d", len(typings), len(messages))
	}
	if contactsCalls != 1 {
		t.Fatalf("expected 1 debounced OnContactsChanged call, got %d", contactsCalls)
	}
	if disconnectedCalls != 2 {
		t.Fatalf("expected 2 OnDisconnected calls (StreamReplaced + LoggedOut), got %d", disconnectedCalls)
	}
	if len(statuses) == 0 {
		t.Fatal("expected OnStatus notifications")
	}

	// Close is idempotent.
	if err := cli.Close(); err != nil {
		t.Fatalf("first Close failed: %v", err)
	}
	if err := cli.Close(); err != nil {
		t.Fatalf("second Close failed: %v", err)
	}
}

func TestDMIdentityTypingVsMessageMatch(t *testing.T) {
	ctx := context.Background()
	now := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	pn := types.NewJID("905551112233", types.DefaultUserServer)
	lid := types.NewJID("9988776655", types.HiddenUserServer)
	msg := &events.Message{
		Info: types.MessageInfo{
			MessageSource: types.MessageSource{Chat: pn, Sender: pn},
			ID:            "M1",
		},
		Message: &waE2E.Message{Conversation: proto.String("hi")},
	}
	typing := &events.ChatPresence{
		MessageSource: types.MessageSource{Chat: lid, Sender: lid},
		State:         types.ChatPresenceComposing,
	}
	msgSig, ok := messageFromEvent(ctx, msg, now, nil, nil)
	if !ok {
		t.Fatal("message ignored")
	}

	t.Run("mapping via whatsmeow store", func(t *testing.T) {
		lookup := func(_ context.Context, l types.JID) (types.JID, error) {
			if l.User == lid.User {
				return pn, nil
			}
			return types.EmptyJID, nil
		}
		sig, ok := typingFromEvent(ctx, typing, now, lookup, nil)
		if !ok {
			t.Fatal("typing ignored")
		}
		if sig.Identity.Key() != msgSig.Identity.Key() || sig.ChatID != sig.SenderID {
			t.Fatalf("typing %+v != message %+v", sig.Identity, msgSig.Identity)
		}
	})

	t.Run("mapping via LID cache", func(t *testing.T) {
		cache := newMemLIDCache()
		_ = cache.PutLIDMapping(ctx, lid.String(), pn.String())
		sig, ok := typingFromEvent(ctx, typing, now, nil, newLIDMemo(cache, 10))
		if !ok {
			t.Fatal("typing ignored")
		}
		if sig.Identity.Key() != msgSig.Identity.Key() || sig.ChatID != sig.SenderID {
			t.Fatalf("typing %+v != message %+v", sig.Identity, msgSig.Identity)
		}
	})

	t.Run("message LID with Chat PN", func(t *testing.T) {
		m := &events.Message{
			Info: types.MessageInfo{
				MessageSource: types.MessageSource{Chat: pn, Sender: lid},
				ID:            "M2",
			},
			Message: &waE2E.Message{Conversation: proto.String("hi")},
		}
		sig, ok := messageFromEvent(ctx, m, now, nil, nil)
		if !ok || sig.Identity.Key() != msgSig.Identity.Key() {
			t.Fatalf("got %+v ok=%v want %+v", sig.Identity, ok, msgSig.Identity)
		}
	})
}

func TestLIDMemoWritesOnlyWhenNewOrChanged(t *testing.T) {
	ctx := context.Background()
	inner := newMemLIDCache()
	memo := newLIDMemo(inner, 3)
	pn := types.NewJID("905551112233", types.DefaultUserServer)
	lid := types.NewJID("9988776655", types.HiddenUserServer)
	for range 5 {
		normalizeJID(ctx, pn, lid, nil, memo)
		normalizeJID(ctx, lid, pn, nil, memo)
	}
	if inner.puts != 1 {
		t.Fatalf("puts = %d, want 1", inner.puts)
	}
	pn2 := types.NewJID("905550000000", types.DefaultUserServer)
	normalizeJID(ctx, pn2, lid, nil, memo)
	if inner.puts != 2 {
		t.Fatalf("changed mapping not written, puts = %d", inner.puts)
	}
	// Resolution is served from memory even if the backing cache is emptied.
	inner.mu.Lock()
	inner.lidToPN = map[string]string{}
	inner.mu.Unlock()
	if got, _ := normalizeJID(ctx, lid, types.EmptyJID, nil, memo); got != pn2.String() {
		t.Fatalf("memory resolve = %q", got)
	}
	// Bounded: exceeding max resets the map without error.
	for i := range 10 {
		_ = memo.PutLIDMapping(ctx, "l"+string(rune('a'+i))+"@lid", "p@s.whatsapp.net")
	}
	memo.mu.Lock()
	n := len(memo.m)
	memo.mu.Unlock()
	if n > 3 {
		t.Fatalf("memo size %d exceeds bound", n)
	}
}

func TestLoggedOutDoesNotDeadlockUnderDispatchLock(t *testing.T) {
	discardLog := slog.New(slog.NewTextHandler(io.Discard, nil))
	container := &fakeDeviceContainer{}
	var disc int
	var dmu sync.Mutex
	cli, err := newClientWithContainer(context.Background(), Config{
		Log: discardLog,
		Handlers: Handlers{OnDisconnected: func() {
			dmu.Lock()
			disc++
			dmu.Unlock()
		}},
	}, discardLog, nil, container)
	if err != nil {
		t.Fatal(err)
	}
	defer func() { _ = cli.Close() }()

	cli.mu.Lock()
	old := cli.wa
	cli.mu.Unlock()
	meJID := types.NewJID("905551234567", types.DefaultUserServer)
	old.Store.ID = &meJID

	// whatsmeow's dispatchEvent holds eventHandlersLock.RLock while running
	// handlers, and RemoveEventHandlers takes the write lock. Reproduce that
	// discipline with a RWMutex: detaching must never happen synchronously.
	var dispatchLock sync.RWMutex
	detached := make(chan struct{})
	cli.removeHandlers = func(*whatsmeow.Client) {
		go func() {
			dispatchLock.Lock()
			dispatchLock.Unlock()
			close(detached)
		}()
	}

	done := make(chan struct{})
	go func() {
		defer close(done)
		dispatchLock.RLock()
		defer dispatchLock.RUnlock()
		cli.boundHandler(old)(&events.LoggedOut{Reason: events.ConnectFailureLoggedOut})
	}()
	select {
	case <-done:
	case <-time.After(5 * time.Second):
		t.Fatal("LoggedOut handler deadlocked under dispatch read lock")
	}
	select {
	case <-detached:
	case <-time.After(5 * time.Second):
		t.Fatal("old client handlers were never detached")
	}

	statusDone := make(chan model.Status, 1)
	go func() { statusDone <- cli.Status() }()
	select {
	case st := <-statusDone:
		if st.Conn != model.ConnLoggedOut {
			t.Fatalf("status = %+v, want logged_out", st)
		}
	case <-time.After(5 * time.Second):
		t.Fatal("Status() hung after LoggedOut")
	}
	dmu.Lock()
	if disc != 1 {
		t.Fatalf("OnDisconnected calls = %d, want 1", disc)
	}
	dmu.Unlock()

	cli.mu.Lock()
	fresh := cli.wa
	cli.mu.Unlock()
	if fresh == old || fresh.Store.ID != nil {
		t.Fatal("expected fresh unpaired client after LoggedOut")
	}
	if !old.Store.Deleted {
		t.Fatal("old device should be deleted")
	}

	// Events from the replaced client are ignored; the fresh client's are handled.
	cli.boundHandler(old)(&events.PairError{Error: errors.New("stale")})
	if st := cli.Status(); st.LastError == "stale" {
		t.Fatal("event from replaced client was processed")
	}
	cli.boundHandler(fresh)(&events.PairError{Error: errors.New("live")})
	if st := cli.Status(); st.LastError != "live" {
		t.Fatalf("fresh client event ignored: %+v", st)
	}
}

func TestGroupsCache(t *testing.T) {
	var g groupsCache
	t0 := time.Date(2026, 11, 28, 12, 0, 0, 0, time.UTC)
	if _, ok := g.get(t0); ok {
		t.Fatal("empty cache must miss")
	}
	g.set([]model.Contact{{ID: "g@g.us", IsGroup: true}}, t0)
	if l, ok := g.get(t0.Add(groupsCacheTTL - time.Second)); !ok || len(l) != 1 {
		t.Fatal("expected hit before TTL")
	}
	if _, ok := g.get(t0.Add(groupsCacheTTL)); ok {
		t.Fatal("expected miss at TTL")
	}
	g.set([]model.Contact{{ID: "g@g.us"}}, t0)
	g.invalidate()
	if _, ok := g.get(t0); ok {
		t.Fatal("expected miss after invalidate")
	}
	if l, ok := g.stale(); !ok || len(l) != 1 {
		t.Fatal("stale should keep last list")
	}
}

func TestPushNameRecording(t *testing.T) {
	ctx := context.Background()
	discardLog := slog.New(slog.NewTextHandler(io.Discard, nil))

	type got struct{ jid, name string }
	var mu sync.Mutex
	var recorded []got

	cli, err := newClientWithContainer(ctx, Config{
		Platform: "linux", Version: "2.0.0", Log: discardLog, LIDs: newMemLIDCache(),
		Handlers: Handlers{OnPushName: func(jid, name string) {
			mu.Lock()
			recorded = append(recorded, got{jid, name})
			mu.Unlock()
		}},
	}, discardLog, nil, &fakeDeviceContainer{})
	if err != nil {
		t.Fatalf("newClientWithContainer: %v", err)
	}
	defer func() { _ = cli.Close() }()

	me := types.JID{User: "905320000000", Device: 3, Server: types.DefaultUserServer}
	meLID := types.JID{User: "9990001", Server: types.HiddenUserServer}
	cli.wa.Store.ID = &me
	cli.wa.Store.LID = meLID

	ali := types.NewJID("905321000001", types.DefaultUserServer)
	lid := types.NewJID("5550001", types.HiddenUserServer)
	group := types.NewJID("120363000001", types.GroupServer)

	msg := func(chat, sender types.JID, push string, fromMe bool) *events.Message {
		return &events.Message{
			Info: types.MessageInfo{
				MessageSource: types.MessageSource{Chat: chat, Sender: sender, IsFromMe: fromMe, IsGroup: chat.Server == types.GroupServer},
				ID:            "M", PushName: push, Timestamp: time.Now(),
			},
			// Reactions/non-content messages still carry the push name.
			Message: &waE2E.Message{},
		}
	}

	// Incoming DM message: recorded for the canonical PN.
	cli.handleEvent(msg(ali, ali, "Ali V.", false))
	// Same name again: served from cache, no second call.
	cli.handleEvent(msg(ali, ali, "Ali V.", false))
	// Meaningless names: ignored.
	for _, bad := range []string{"", " ", ".", "..", "-", "_"} {
		cli.handleEvent(msg(ali, ali, bad, false))
	}
	// Own messages and own PushName events: never recorded.
	cli.handleEvent(msg(ali, me, "Ben", true))
	cli.handleEvent(&events.PushName{JID: me, NewPushName: "Ben"})
	cli.handleEvent(&events.PushName{JID: meLID, NewPushName: "Ben"})
	// Group message: recorded for the participant, not the group.
	cli.handleEvent(msg(group, lid, "Gizli Veli", false))
	// Changed name is reported again.
	cli.handleEvent(msg(ali, ali, "Ali Veli", false))
	// events.PushName for another user.
	zed := types.NewJID("905321000009", types.DefaultUserServer)
	cli.handleEvent(&events.PushName{JID: zed, NewPushName: "  Zed  "})
	cli.handleEvent(&events.PushName{JID: zed, NewPushName: "Zed"}) // unchanged after trimming

	want := []got{
		{"905321000001@s.whatsapp.net", "Ali V."},
		{"5550001@lid", "Gizli Veli"},
		{"905321000001@s.whatsapp.net", "Ali Veli"},
		{"905321000009@s.whatsapp.net", "Zed"},
	}
	mu.Lock()
	defer mu.Unlock()
	if len(recorded) != len(want) {
		t.Fatalf("recorded = %+v, want %+v", recorded, want)
	}
	for i := range want {
		if recorded[i] != want[i] {
			t.Fatalf("recorded[%d] = %+v, want %+v", i, recorded[i], want[i])
		}
	}

	if !cli.isSelf(types.JID{User: "905320000000", Device: 7, Server: types.DefaultUserServer}) || !cli.isSelf(meLID) || cli.isSelf(ali) {
		t.Fatal("isSelf must match own PN (any device) and LID only")
	}
}
