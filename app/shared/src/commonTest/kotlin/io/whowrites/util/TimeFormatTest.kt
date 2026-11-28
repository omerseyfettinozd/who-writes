package io.whowrites.util

import kotlinx.datetime.LocalDate
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimeFormatTest {

    @Test
    fun formatsDurationsInTurkishAndEnglish() {
        assertEquals("0 sn", formatDuration(0L))
        assertEquals("< 1 sn", formatDuration(450L))
        assertEquals("14 sn", formatDuration(14_000L))
        assertEquals("2 dk 5 sn", formatDuration(125_000L))
        assertEquals("2 dk", formatDuration(120_000L))
        assertEquals("1 sa 2 dk", formatDuration(3_720_000L))

        assertEquals("14s", formatDuration(14_000L, isEnglish = true))
        assertEquals("2m 5s", formatDuration(125_000L, isEnglish = true))
    }

    @Test
    fun formatsDayHeadersAndClockTime() {
        val today = LocalDate(2026, Month.NOVEMBER, 28)
        assertEquals("BUGÜN", formatDayHeader(today, today))
        assertEquals("DÜN", formatDayHeader(LocalDate(2026, Month.NOVEMBER, 27), today))
        assertEquals("25 KASIM", formatDayHeader(LocalDate(2026, Month.NOVEMBER, 25), today))
        assertEquals("25 KASIM 2025", formatDayHeader(LocalDate(2025, Month.NOVEMBER, 25), today))

        assertEquals("TODAY", formatDayHeader(today, today, isEnglish = true))
        assertEquals("YESTERDAY", formatDayHeader(LocalDate(2026, Month.NOVEMBER, 27), today, isEnglish = true))
        assertEquals("25 NOVEMBER", formatDayHeader(LocalDate(2026, Month.NOVEMBER, 25), today, isEnglish = true))

        assertEquals("Bugün", formatDayPill(today, today))
        assertEquals("Dün", formatDayPill(LocalDate(2026, Month.NOVEMBER, 27), today))
        assertEquals("25 Kas", formatDayPill(LocalDate(2026, Month.NOVEMBER, 25), today))
        assertEquals("25 Kas 2025", formatDayPill(LocalDate(2025, Month.NOVEMBER, 25), today))
        assertEquals("Today", formatDayPill(today, today, isEnglish = true))
        assertEquals("25 Nov", formatDayPill(LocalDate(2026, Month.NOVEMBER, 25), today, isEnglish = true))
        assertEquals("KİŞİLER", "kişiler".uppercaseLocalized(isEnglish = false))

        // 2026-11-28T21:42:00Z -> UTC = 21:42
        val epochMs = 1_795_815_720_000L
        assertEquals("21:42", formatClockTime(epochMs, TimeZone.UTC))
    }

    @Test
    fun masksPhoneAndParsesDeepLinks() {
        assertEquals("9055******67", maskPhone("905551234567"))

        val jid = "905551234567@s.whatsapp.net"
        val encoded = encodeRouteParam(jid)
        assertEquals(jid, decodeRouteParam(encoded))

        assertEquals(jid, parseDeepLinkContactId("whowrites://contact/$encoded"))
        assertEquals(jid, parseDeepLinkContactId("whowrites://contact/$jid"))
        assertNull(parseDeepLinkContactId("https://example.com/contact/1"))
        assertNull(parseDeepLinkContactId("whowrites://contact/"))
    }

    @Test
    fun buildsFolderUriFromExportPaths() {
        assertEquals(
            "file:///home/ali%20veli/.local/share/who-writes/exports",
            fileFolderUri("/home/ali veli/.local/share/who-writes/exports/who-writes-2026.json"),
        )
        assertEquals(
            "file:///C:/Users/Test%20User/AppData/WhoWrites/exports",
            fileFolderUri("C:\\Users\\Test User\\AppData\\WhoWrites\\exports\\who-writes.csv"),
        )
    }

    @Test
    fun normalizesDisplayTextParsesPhoneDigitsAndFormatsDecimalSeconds() {
        assertEquals(
            "Ayşe - Tasarım-",
            normalizeDisplayText("Ayşe\u00A0\u2011\u00A0Tasarım\u00AD"),
        )
        assertEquals("a-b", normalizeDisplayText("a\u2010b"))
        assertEquals("c-d", normalizeDisplayText("c\u00ADd"))

        assertEquals("905551234567", phoneDigitsFromJid("905551234567@s.whatsapp.net"))
        assertNull(phoneDigitsFromJid("12345678901234@lid"))
        assertNull(phoneDigitsFromJid("12345678901234@hosted.lid"))
        assertNull(phoneDigitsFromJid("1203630001@g.us"))

        assertEquals("1,5", formatDecimalSeconds(1_500L, isEnglish = false))
        assertEquals("1.5", formatDecimalSeconds(1_500L, isEnglish = true))
    }
}
