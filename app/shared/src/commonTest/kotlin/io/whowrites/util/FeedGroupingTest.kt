package io.whowrites.util

import io.whowrites.model.Session
import io.whowrites.model.SessionMedia
import io.whowrites.model.SessionState
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FeedGroupingTest {

    private fun session(
        id: String,
        chatId: String,
        senderId: String = chatId,
        isGroup: Boolean = false,
        state: String = SessionState.SENT,
        media: String = SessionMedia.TEXT,
        startedAt: Long,
        senderTitle: String = "Mehmet",
        chatTitle: String = if (isGroup) "Aile" else senderTitle,
    ) = Session(
        id = id,
        chatId = chatId,
        senderId = senderId,
        isGroup = isGroup,
        senderTitle = senderTitle,
        chatTitle = chatTitle,
        media = media,
        state = state,
        startedAt = startedAt,
    )

    @Test
    fun groupsByDayAndChatIdWithLiveRowsFirst() {
        // 2026-11-28 UTC timestamps
        val day1Base = 1_795_850_000_000L
        val day0Base = day1Base - 86_400_000L

        val items = listOf(
            session("s1", "ali@s.whatsapp.net", state = SessionState.ABANDONED, startedAt = day1Base + 10_000L, senderTitle = "Ali"),
            session("s2", "ali@s.whatsapp.net", state = SessionState.ABANDONED, startedAt = day1Base + 30_000L, senderTitle = "Ali"),
            session("s3", "ali@s.whatsapp.net", state = SessionState.SENT, startedAt = day1Base + 40_000L, senderTitle = "Ali"),
            session("s4", "ayse@s.whatsapp.net", state = SessionState.COMPOSING, startedAt = day1Base + 5_000L, senderTitle = "Ayşe"),
            session("s5", "grp@g.us", "mehmet@s.whatsapp.net", isGroup = true, state = SessionState.ABANDONED, media = SessionMedia.AUDIO, startedAt = day1Base + 20_000L, chatTitle = "Au"),
            session("s6", "grp@g.us", "ali@s.whatsapp.net", isGroup = true, state = SessionState.SENT, startedAt = day1Base + 25_000L, chatTitle = "Au"),
            session("s7", "ali@s.whatsapp.net", state = SessionState.SENT, startedAt = day0Base, senderTitle = "Ali"),
        )

        val sections = groupFeedSessionsByDay(items, TimeZone.UTC)
        assertEquals(2, sections.size)

        val todaySection = sections[0]
        assertEquals(3, todaySection.rows.size)
        // Live row ("Ayşe") floats to top of its day even with earlier startedAt.
        assertEquals("ayse@s.whatsapp.net", todaySection.rows[0].chatId)
        assertTrue(todaySection.rows[0].isLive)

        // Second is "Ali" (latest startedAt = +40s, 3 sessions, 2 ghost, 1 sent).
        val aliRow = todaySection.rows[1]
        assertEquals("ali@s.whatsapp.net", aliRow.chatId)
        assertFalse(aliRow.isLive)
        assertEquals(3, aliRow.totalCount)
        assertEquals(2, aliRow.ghostCount)
        assertEquals(1, aliRow.sentCount)
        assertEquals("s3", aliRow.latestSession.id)

        // Third is group "Au" (2 sessions from different senders aggregated into 1 group row).
        val grpRow = todaySection.rows[2]
        assertEquals("grp@g.us", grpRow.chatId)
        assertTrue(grpRow.isGroup)
        assertEquals("Au", grpRow.displayTitle)
        assertEquals(2, grpRow.totalCount)
        assertEquals(1, grpRow.ghostCount)
        assertEquals(1, grpRow.audioCount)

        // Older day has its own separate row for Ali.
        assertEquals(1, sections[1].rows.size)
        assertEquals("s7", sections[1].rows[0].latestSession.id)
    }
}
