package io.whowrites.util

import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionState
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone

/**
 * Aggregated daily row for one contact or group on the Feed screen (DESIGN v2.2 §K3).
 */
data class FeedDailyRow(
    val key: String,
    val date: LocalDate,
    val chatId: String,
    val isGroup: Boolean,
    val displayTitle: String,
    val latestSession: Session,
    val sessions: List<Session>,
    val isLive: Boolean,
    val totalCount: Int,
    val ghostCount: Int,
    val sentCount: Int,
    val audioCount: Int,
)

data class FeedDaySection(
    val date: LocalDate,
    val rows: List<FeedDailyRow>,
)

/**
 * Groups feed sessions by day and chatId so each contact or group has one row per day.
 * Live sessions float to the top of their day section.
 */
fun groupFeedSessionsByDay(
    sessions: List<Session>,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): List<FeedDaySection> {
    if (sessions.isEmpty()) return emptyList()

    val byDay = LinkedHashMap<LocalDate, MutableList<Session>>()
    for (session in sessions) {
        val date = dayKey(session.startedAt, timeZone)
        byDay.getOrPut(date) { mutableListOf() }.add(session)
    }

    return byDay.entries
        .sortedByDescending { it.key }
        .map { (date, daySessions) ->
            val byChat = LinkedHashMap<String, MutableList<Session>>()
            for (s in daySessions) {
                val cid = s.chatId.ifBlank { s.senderId }
                byChat.getOrPut(cid) { mutableListOf() }.add(s)
            }
            val rows = byChat.entries.map { (chatId, chatSessions) ->
                val ordered = chatSessions.sortedWith(
                    compareByDescending<Session> { it.isOpen }
                        .thenByDescending { it.startedAt },
                )
                val latest = ordered.first()
                val title = if (latest.isGroup) latest.chatDisplayName() else latest.senderDisplayName()
                FeedDailyRow(
                    key = "${date}_$chatId",
                    date = date,
                    chatId = chatId,
                    isGroup = latest.isGroup,
                    displayTitle = title,
                    latestSession = latest,
                    sessions = ordered,
                    isLive = ordered.any { it.isOpen },
                    totalCount = ordered.size,
                    ghostCount = ordered.count { it.state == SessionState.ABANDONED },
                    sentCount = ordered.count { it.state == SessionState.SENT },
                    audioCount = ordered.count {
                        it.media == SessionMedia.AUDIO || it.media == SessionMedia.MIXED
                    },
                )
            }.sortedWith(
                compareByDescending<FeedDailyRow> { it.isLive }
                    .thenByDescending { it.latestSession.startedAt },
            )
            FeedDaySection(date = date, rows = rows)
        }
}
