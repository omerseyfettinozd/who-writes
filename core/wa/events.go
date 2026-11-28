package wa

import (
	"context"
	"sync"
	"time"

	"go.mau.fi/whatsmeow/proto/waE2E"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

func shouldIgnoreSource(src types.MessageSource) bool {
	if src.IsFromMe {
		return true
	}
	if src.Chat.Server == types.BroadcastServer || src.Chat.Server == types.NewsletterServer {
		return true
	}
	if src.Sender.Server == types.BroadcastServer || src.Sender.Server == types.NewsletterServer {
		return true
	}
	if src.Chat.IsEmpty() && src.Sender.IsEmpty() {
		return true
	}
	return false
}

func normalizeIdentity(ctx context.Context, src types.MessageSource, waLIDs lidStoreLookup, cache LIDCache) (model.Identity, bool) {
	isGroup := src.IsGroup || src.Chat.Server == types.GroupServer
	if isGroup {
		chatID := src.Chat.ToNonAD().String()
		senderID, _ := normalizeJID(ctx, src.Sender, src.SenderAlt, waLIDs, cache)
		if chatID == "" || senderID == "" {
			return model.Identity{}, false
		}
		return model.Identity{
			ChatID:   chatID,
			SenderID: senderID,
			IsGroup:  true,
		}, true
	}

	// DM resolution order (shared by typing and message events): Sender PN ->
	// SenderAlt PN -> Chat PN -> RecipientAlt PN, then LID lookups
	// (whatsmeow store -> in-memory map -> LIDCache) inside normalizeJID.
	cands := []types.JID{src.Sender, src.SenderAlt, src.Chat, src.RecipientAlt}
	var pnJID, lidJID types.JID
	for _, j := range cands {
		j = j.ToNonAD()
		switch {
		case j.IsEmpty():
		case isPNServer(j.Server):
			if pnJID.IsEmpty() {
				pnJID = j
			}
		case isLIDServer(j.Server):
			if lidJID.IsEmpty() {
				lidJID = j
			}
		}
	}
	primary, alt := pnJID, lidJID
	if primary.IsEmpty() {
		primary, alt = lidJID, types.EmptyJID
	}
	if primary.IsEmpty() {
		primary = src.Sender
		if primary.IsEmpty() {
			primary = src.Chat
		}
	}
	senderID, _ := normalizeJID(ctx, primary, alt, waLIDs, cache)
	if senderID == "" {
		return model.Identity{}, false
	}
	return model.Identity{
		ChatID:   senderID,
		SenderID: senderID,
		IsGroup:  false,
	}, true
}

func typingFromEvent(ctx context.Context, evt *events.ChatPresence, at time.Time, waLIDs lidStoreLookup, cache LIDCache) (model.TypingSignal, bool) {
	if evt == nil || shouldIgnoreSource(evt.MessageSource) {
		return model.TypingSignal{}, false
	}

	var state string
	switch evt.State {
	case types.ChatPresenceComposing:
		state = model.StateComposing
	case types.ChatPresencePaused:
		state = model.StatePaused
	default:
		return model.TypingSignal{}, false
	}

	media := model.MediaText
	if evt.Media == types.ChatPresenceMediaAudio {
		media = model.MediaAudio
	}

	id, ok := normalizeIdentity(ctx, evt.MessageSource, waLIDs, cache)
	if !ok {
		return model.TypingSignal{}, false
	}

	return model.TypingSignal{
		Identity: id,
		State:    state,
		Media:    media,
		At:       at,
	}, true
}

// unwrapMessage opens WhatsApp wrapper containers (ViewOnce, Ephemeral,
// DocumentWithCaption, etc.). It returns isEdit=true if an EditedMessage
// wrapper is encountered.
func unwrapMessage(msg *waE2E.Message) (inner *waE2E.Message, isEdit bool) {
	cur := msg
	for range 8 {
		if cur == nil {
			return nil, false
		}
		if cur.GetEditedMessage() != nil {
			return nil, true
		}
		switch {
		case cur.GetDeviceSentMessage().GetMessage() != nil:
			cur = cur.GetDeviceSentMessage().GetMessage()
		case cur.GetBotInvokeMessage().GetMessage() != nil:
			cur = cur.GetBotInvokeMessage().GetMessage()
		case cur.GetEphemeralMessage().GetMessage() != nil:
			cur = cur.GetEphemeralMessage().GetMessage()
		case cur.GetViewOnceMessage().GetMessage() != nil:
			cur = cur.GetViewOnceMessage().GetMessage()
		case cur.GetViewOnceMessageV2().GetMessage() != nil:
			cur = cur.GetViewOnceMessageV2().GetMessage()
		case cur.GetViewOnceMessageV2Extension().GetMessage() != nil:
			cur = cur.GetViewOnceMessageV2Extension().GetMessage()
		case cur.GetSpoilerMessage().GetMessage() != nil:
			cur = cur.GetSpoilerMessage().GetMessage()
		case cur.GetGroupMentionedMessage().GetMessage() != nil:
			cur = cur.GetGroupMentionedMessage().GetMessage()
		case cur.GetAudioStickerMessage().GetMessage() != nil:
			cur = cur.GetAudioStickerMessage().GetMessage()
		case cur.GetLottieStickerMessage().GetMessage() != nil:
			cur = cur.GetLottieStickerMessage().GetMessage()
		case cur.GetDocumentWithCaptionMessage().GetMessage() != nil:
			cur = cur.GetDocumentWithCaptionMessage().GetMessage()
		case cur.GetEventCoverImage().GetMessage() != nil:
			cur = cur.GetEventCoverImage().GetMessage()
		case cur.GetPollCreationMessageV4().GetMessage() != nil:
			cur = cur.GetPollCreationMessageV4().GetMessage()
		case cur.GetPollCreationOptionImageMessage().GetMessage() != nil:
			cur = cur.GetPollCreationOptionImageMessage().GetMessage()
		case cur.GetAssociatedChildMessage().GetMessage() != nil:
			cur = cur.GetAssociatedChildMessage().GetMessage()
		case cur.GetQuestionMessage().GetMessage() != nil:
			cur = cur.GetQuestionMessage().GetMessage()
		case cur.GetQuestionReplyMessage().GetMessage() != nil:
			cur = cur.GetQuestionReplyMessage().GetMessage()
		case cur.GetBotForwardedMessage().GetMessage() != nil:
			cur = cur.GetBotForwardedMessage().GetMessage()
		case cur.GetLimitSharingMessage().GetMessage() != nil:
			cur = cur.GetLimitSharingMessage().GetMessage()
		default:
			return cur, false
		}
	}
	return cur, false
}

// isContentMessage reports whether msg contains real user-authored content
// (text, media, audio, sticker, location, contact card, poll creation, etc.).
// Reactions, protocol messages (revoke/edit/ephemeral setting), poll updates,
// keep/pin actions, and senderKeyDistribution-only envelopes return false.
func isContentMessage(msg *waE2E.Message) bool {
	inner, isEdit := unwrapMessage(msg)
	if isEdit || inner == nil {
		return false
	}

	if inner.Conversation != nil && *inner.Conversation != "" {
		return true
	}

	return inner.ExtendedTextMessage != nil ||
		inner.ImageMessage != nil ||
		inner.VideoMessage != nil ||
		inner.AudioMessage != nil ||
		inner.DocumentMessage != nil ||
		inner.StickerMessage != nil ||
		inner.PtvMessage != nil ||
		inner.LocationMessage != nil ||
		inner.LiveLocationMessage != nil ||
		inner.ContactMessage != nil ||
		inner.ContactsArrayMessage != nil ||
		inner.PollCreationMessage != nil ||
		inner.PollCreationMessageV2 != nil ||
		inner.PollCreationMessageV3 != nil ||
		inner.PollCreationMessageV5 != nil ||
		inner.PollCreationMessageV6 != nil ||
		inner.PollCreationOptionImageMessage != nil ||
		inner.PollAddOptionMessage != nil ||
		inner.AlbumMessage != nil ||
		inner.StickerPackMessage != nil ||
		inner.MusicMessage != nil ||
		inner.InstantImageMessage != nil ||
		inner.InstantVideoMessage != nil ||
		inner.EventMessage != nil ||
		inner.EventInviteMessage != nil ||
		inner.GroupInviteMessage != nil ||
		inner.NewsletterAdminInviteMessage != nil ||
		inner.NewsletterFollowerInviteMessageV2 != nil ||
		inner.CommentMessage != nil ||
		inner.EncCommentMessage != nil ||
		inner.ScheduledCallCreationMessage != nil ||
		inner.TemplateMessage != nil ||
		inner.TemplateButtonReplyMessage != nil ||
		inner.ProductMessage != nil ||
		inner.ListMessage != nil ||
		inner.ListResponseMessage != nil ||
		inner.OrderMessage != nil ||
		inner.InvoiceMessage != nil ||
		inner.ButtonsMessage != nil ||
		inner.ButtonsResponseMessage != nil ||
		inner.InteractiveMessage != nil ||
		inner.InteractiveResponseMessage != nil ||
		inner.HighlyStructuredMessage != nil ||
		inner.SendPaymentMessage != nil ||
		inner.RequestPaymentMessage != nil ||
		inner.DeclinePaymentRequestMessage != nil ||
		inner.CancelPaymentRequestMessage != nil ||
		inner.PaymentInviteMessage != nil ||
		inner.PaymentReminderMessage != nil ||
		inner.SplitPaymentMessage != nil ||
		inner.SplitPaymentUpdateMessage != nil ||
		inner.PaymentDetailsMessage != nil ||
		inner.RequestPhoneNumberMessage != nil ||
		inner.RequestLocationMessage != nil ||
		inner.RequestLocationUpdateMessage != nil ||
		inner.RichResponseMessage != nil ||
		inner.QuestionResponseMessage != nil ||
		inner.StatusQuestionAnswerMessage != nil ||
		inner.StatusQuotedMessage != nil ||
		inner.ConditionalRevealMessage != nil
}

func messageFromEvent(ctx context.Context, evt *events.Message, at time.Time, waLIDs lidStoreLookup, cache LIDCache) (model.MessageSignal, bool) {
	if evt == nil || shouldIgnoreSource(evt.Info.MessageSource) {
		return model.MessageSignal{}, false
	}
	if evt.Info.DeviceSentMeta != nil {
		return model.MessageSignal{}, false
	}
	if evt.RawMessage != nil && evt.RawMessage.GetDeviceSentMessage() != nil {
		return model.MessageSignal{}, false
	}
	if evt.IsEdit || evt.Info.Edit != types.EditAttributeEmpty {
		return model.MessageSignal{}, false
	}
	if evt.RawMessage != nil && evt.RawMessage.GetEditedMessage() != nil {
		return model.MessageSignal{}, false
	}

	msg := evt.Message
	if msg == nil {
		msg = evt.RawMessage
	}
	if !isContentMessage(msg) {
		return model.MessageSignal{}, false
	}

	id, ok := normalizeIdentity(ctx, evt.Info.MessageSource, waLIDs, cache)
	if !ok {
		return model.MessageSignal{}, false
	}

	// Stamp with the local receive time (same clock as typing signals), not
	// the 1 s resolution server timestamp.
	return model.MessageSignal{
		Identity:  id,
		MessageID: evt.Info.ID,
		At:        at,
	}, true
}

// stoppableTimer abstracts *time.Timer for deterministic tests without time.Sleep.
type stoppableTimer interface {
	Stop() bool
}

type afterFuncFn func(d time.Duration, f func()) stoppableTimer

func stdAfterFunc(d time.Duration, f func()) stoppableTimer {
	return time.AfterFunc(d, f)
}

type debouncer struct {
	mu        sync.Mutex
	delay     time.Duration
	afterFunc afterFuncFn
	timer     stoppableTimer
	stopped   bool
	fn        func()
}

func newDebouncer(delay time.Duration, af afterFuncFn, fn func()) *debouncer {
	if af == nil {
		af = stdAfterFunc
	}
	return &debouncer{
		delay:     delay,
		afterFunc: af,
		fn:        fn,
	}
}

func (d *debouncer) Trigger() {
	d.mu.Lock()
	defer d.mu.Unlock()
	if d.stopped || d.fn == nil {
		return
	}
	if d.timer != nil {
		d.timer.Stop()
	}
	d.timer = d.afterFunc(d.delay, func() {
		d.mu.Lock()
		stopped := d.stopped
		d.timer = nil
		d.mu.Unlock()
		if !stopped {
			d.fn()
		}
	})
}

func (d *debouncer) Stop() {
	d.mu.Lock()
	defer d.mu.Unlock()
	d.stopped = true
	if d.timer != nil {
		d.timer.Stop()
		d.timer = nil
	}
}
