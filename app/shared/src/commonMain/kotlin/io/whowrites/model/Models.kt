package io.whowrites.model

import kotlinx.serialization.Serializable

object ConnState {
    const val UNPAIRED = "unpaired"
    const val PAIRING = "pairing"
    const val CONNECTING = "connecting"
    const val CONNECTED = "connected"
    const val DISCONNECTED = "disconnected"
    const val LOGGED_OUT = "logged_out"
}

object SessionState {
    const val COMPOSING = "composing"
    const val PAUSED = "paused"
    const val SENT = "sent"
    const val ABANDONED = "abandoned"
    const val BLIP = "blip"
    const val UNKNOWN = "unknown"
}

object SessionMedia {
    const val TEXT = ""
    const val AUDIO = "audio"
    const val MIXED = "mixed"
}

object SessionReason {
    const val NONE = ""
    const val PAUSED = "paused"
    const val TIMEOUT = "timeout"
    const val DISCONNECT = "disconnect"
    const val LATE_MESSAGE = "late_message"
}

object RuleMode {
    const val ALL = "all"
    const val GHOST = "ghost"
    const val LOG = "log"
    const val OFF = "off"
}

object NotificationKind {
    const val TYPING = "typing"
    const val GHOST = "ghost"
    const val HEALTH = "health"
}

@Serializable
data class Me(
    val jid: String,
    val name: String = "",
    val phone: String = "",
)

@Serializable
data class Status(
    val conn: String = ConnState.UNPAIRED,
    val me: Me? = null,
    val since: Long = 0L,
    val lastError: String? = null,
    val online: Boolean = false,
    val version: String = "",
    val platform: String = "",
)

@Serializable
data class Session(
    val id: String,
    val chatId: String,
    val senderId: String,
    val isGroup: Boolean = false,
    val chatName: String = "",
    val senderName: String = "",
    val senderTitle: String? = null,
    val senderSubtitle: String? = null,
    val chatTitle: String? = null,
    val media: String = SessionMedia.TEXT,
    val state: String,
    val reason: String = SessionReason.NONE,
    val startedAt: Long = 0L,
    val lastSignalAt: Long = 0L,
    val pausedAt: Long? = null,
    val endedAt: Long? = null,
    val signals: Int = 0,
    val typedMs: Long = 0L,
    val notified: Boolean = false,
) {
    val isOpen: Boolean
        get() = state == SessionState.COMPOSING || state == SessionState.PAUSED
}

@Serializable
data class Contact(
    val id: String,
    val lid: String? = null,
    val name: String = "",
    val pushName: String? = null,
    val phone: String? = null,
    val isGroup: Boolean = false,
    val ghostCount: Int = 0,
    val mode: String? = null,
    val vip: Boolean = false,
    val isSaved: Boolean = false,
    val updatedAt: Long? = null,
)

@Serializable
data class Rule(
    val id: String? = null,
    val groupId: String = "",
    val contactId: String = "",
    val mode: String,
    val vip: Boolean = false,
    val updatedAt: Long? = null,
)

@Serializable
data class QuietHours(
    val enabled: Boolean = false,
    val start: String = "00:00",
    val end: String = "08:00",
    val days: List<Int> = listOf(1, 2, 3, 4, 5, 6, 7),
)

@Serializable
data class Timing(
    val expireAfterMs: Long = 25_000L,
    val sendGraceMs: Long = 6_000L,
    val minGhostTypingMs: Long = 1_500L,
    val lateMessageWindowMs: Long = 20_000L,
)

@Serializable
data class Settings(
    val defaultDmMode: String = RuleMode.ALL,
    val defaultGroupMode: String = RuleMode.GHOST,
    val contactRulesApplyInGroups: Boolean = false,
    val quietHours: QuietHours = QuietHours(),
    val pausedUntil: Long = 0L,
    val rateLimitPer10Min: Int = 6,
    val notifyAudio: Boolean = true,
    val timing: Timing = Timing(),
    val retentionDays: Int = 180,
    val sound: Boolean = true,
    val autostart: Boolean = true,
    val language: String = "tr",
)

@Serializable
data class PeriodCounts(
    val total: Int = 0,
    val ghost: Int = 0,
    val sent: Int = 0,
    val audio: Int = 0,
)

@Serializable
data class TopGhoster(
    val id: String,
    val name: String = "",
    val count: Int = 0,
)

@Serializable
data class Overview(
    val today: PeriodCounts = PeriodCounts(),
    val week: PeriodCounts = PeriodCounts(),
    val topGhosters: List<TopGhoster> = emptyList(),
)

@Serializable
data class ContactStats(
    val total: Int = 0,
    val ghost: Int = 0,
    val sent: Int = 0,
    val audio: Int = 0,
    val blip: Int = 0,
    val avgTypedMs: Long = 0L,
    val longestTypedMs: Long = 0L,
    val hourHistogram: List<Int> = List(24) { 0 },
    val dayHistogram: List<Int> = List(7) { 0 },
    val lastSeenTypingAt: Long? = null,
)

@Serializable
data class Notification(
    val key: String,
    val kind: String,
    val title: String,
    val body: String = "",
    val chatId: String? = null,
    val senderId: String? = null,
    val media: String? = null,
    val silent: Boolean = false,
)

@Serializable
data class ListResult<T>(
    val items: List<T> = emptyList(),
    val nextBefore: Long? = null,
    val nextBeforeId: String? = null,
)

@Serializable
data class OkResult(
    val ok: Boolean = true,
)

@Serializable
data class DeleteResult(
    val deleted: Int = 0,
)

@Serializable
data class ExportResult(
    val path: String? = null,
    val content: String? = null,
)

/** Rehber satırı (ARCHITECTURE §9.4). `title`/`subtitle` çekirdekte DESIGN v2.1 §B kuralıyla üretilir. */
@Serializable
data class ChatSummary(
    val id: String,
    val isGroup: Boolean = false,
    val title: String = "",
    val subtitle: String = "",
    val savedName: String? = null,
    val pushName: String? = null,
    val phone: String? = null,
    val isSaved: Boolean = false,
    val memberCount: Int? = null,
    val lastActivityAt: Long? = null,
    val lastState: String? = null,
    val lastSenderTitle: String? = null,
    val lastTypedMs: Long? = null,
    val ghost: Int = 0,
    val sent: Int = 0,
    val audio: Int = 0,
    val total: Int = 0,
    val mode: String? = null,
    val vip: Boolean = false,
)

@Serializable
data class ChatsResult(
    val items: List<ChatSummary> = emptyList(),
    val total: Int = 0,
)

@Serializable
data class MemberStat(
    val id: String,
    val title: String = "",
    val subtitle: String = "",
    val isSaved: Boolean = false,
    val ghost: Int = 0,
    val sent: Int = 0,
    val audio: Int = 0,
    val total: Int = 0,
    val lastActivityAt: Long? = null,
    val mode: String? = null,
)

@Serializable
data class BusiestSlot(
    val day: Int = 0,
    val hour: Int = 0,
)

@Serializable
data class GroupPulse(
    val group: ChatSummary,
    val live: List<Session> = emptyList(),
    val leaders: List<MemberStat> = emptyList(),
    val members: List<MemberStat> = emptyList(),
    val heatmap: List<List<Int>> = emptyList(),
    val busiest: BusiestSlot? = null,
)
