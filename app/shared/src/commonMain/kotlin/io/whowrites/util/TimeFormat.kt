package io.whowrites.util

import io.whowrites.model.Session
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.Month
import kotlinx.datetime.TimeZone
import kotlinx.datetime.atStartOfDayIn
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalTime::class)
fun systemNowMs(): Long = Clock.System.now().toEpochMilliseconds()

private val MONTHS_TR = arrayOf(
    "OCAK", "ŞUBAT", "MART", "NİSAN", "MAYIS", "HAZİRAN",
    "TEMMUZ", "AĞUSTOS", "EYLÜL", "EKİM", "KASIM", "ARALIK",
)

private val MONTHS_TR_SHORT = arrayOf(
    "Oca", "Şub", "Mar", "Nis", "May", "Haz",
    "Tem", "Ağu", "Eyl", "Eki", "Kas", "Ara",
)

private val MONTHS_EN = arrayOf(
    "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
    "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER",
)

private val MONTHS_EN_SHORT = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

@OptIn(ExperimentalTime::class)
fun epochMsToLocalDateTime(
    epochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): LocalDateTime = Instant.fromEpochMilliseconds(epochMs).toLocalDateTime(timeZone)

fun formatClockTime(
    epochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val ldt = epochMsToLocalDateTime(epochMs, timeZone)
    return "${ldt.hour.toString().padStart(2, '0')}:${ldt.minute.toString().padStart(2, '0')}"
}

fun formatClockTimeWithSeconds(
    epochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): String {
    val ldt = epochMsToLocalDateTime(epochMs, timeZone)
    return "${ldt.hour.toString().padStart(2, '0')}:" +
        "${ldt.minute.toString().padStart(2, '0')}:" +
        ldt.second.toString().padStart(2, '0')
}

fun dayKey(
    epochMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): LocalDate = epochMsToLocalDateTime(epochMs, timeZone).date

fun formatDayHeader(
    date: LocalDate,
    today: LocalDate,
    isEnglish: Boolean = false,
): String {
    val diffDays = today.toEpochDays() - date.toEpochDays()
    return when (diffDays) {
        0L -> if (isEnglish) "TODAY" else "BUGÜN"
        1L -> if (isEnglish) "YESTERDAY" else "DÜN"
        else -> {
            val monthIndex = date.month.ordinal
            val monthName = if (isEnglish) MONTHS_EN[monthIndex] else MONTHS_TR[monthIndex]
            if (date.year == today.year) {
                "${date.day} $monthName"
            } else {
                "${date.day} $monthName ${date.year}"
            }
        }
    }
}

/**
 * Short day separator pill per DESIGN v2.2 §K1 ("Bugün", "Dün", "25 Kas").
 */
fun formatDayPill(
    date: LocalDate,
    today: LocalDate,
    isEnglish: Boolean = false,
): String {
    val diffDays = today.toEpochDays() - date.toEpochDays()
    return when (diffDays) {
        0L -> if (isEnglish) "Today" else "Bugün"
        1L -> if (isEnglish) "Yesterday" else "Dün"
        else -> {
            val monthShort = if (isEnglish) MONTHS_EN_SHORT[date.month.ordinal] else MONTHS_TR_SHORT[date.month.ordinal]
            if (date.year == today.year) {
                "${date.day} $monthShort"
            } else {
                "${date.day} $monthShort ${date.year}"
            }
        }
    }
}

fun String.uppercaseLocalized(isEnglish: Boolean = false): String {
    if (isEnglish) return uppercase()
    val sb = StringBuilder(length)
    for (ch in this) {
        when (ch) {
            'i' -> sb.append('İ')
            'ı' -> sb.append('I')
            else -> sb.append(ch.uppercaseChar())
        }
    }
    return sb.toString()
}

fun formatRelativeDateTime(
    epochMs: Long,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    isEnglish: Boolean = false,
): String {
    val ldt = epochMsToLocalDateTime(epochMs, timeZone)
    val today = epochMsToLocalDateTime(nowMs, timeZone).date
    val diffDays = today.toEpochDays() - ldt.date.toEpochDays()
    val timeStr = formatClockTime(epochMs, timeZone)
    return when (diffDays) {
        0L -> if (isEnglish) "today $timeStr" else "bugün $timeStr"
        1L -> if (isEnglish) "yesterday $timeStr" else "dün $timeStr"
        else -> {
            val monthShort = if (isEnglish) {
                MONTHS_EN_SHORT[ldt.month.ordinal]
            } else {
                MONTHS_TR_SHORT[ldt.month.ordinal]
            }
            "${ldt.day} $monthShort $timeStr"
        }
    }
}

/**
 * Formats a typing duration in milliseconds as "14 sn" / "2 dk 5 sn" (tr) or "14s" / "2m 5s" (en).
 */
fun formatDuration(ms: Long, isEnglish: Boolean = false): String {
    val clamped = ms.coerceAtLeast(0L)
    if (clamped == 0L) return if (isEnglish) "0s" else "0 sn"
    if (clamped < 1_000L) return if (isEnglish) "< 1s" else "< 1 sn"
    val totalSeconds = clamped / 1_000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L

    return if (isEnglish) {
        when {
            hours > 0 -> if (minutes > 0) "${hours}h ${minutes}m" else "${hours}h"
            minutes > 0 -> if (seconds > 0) "${minutes}m ${seconds}s" else "${minutes}m"
            else -> "${seconds}s"
        }
    } else {
        when {
            hours > 0 -> if (minutes > 0) "$hours sa $minutes dk" else "$hours sa"
            minutes > 0 -> if (seconds > 0) "$minutes dk $seconds sn" else "$minutes dk"
            else -> "$seconds sn"
        }
    }
}

/**
 * Formats remaining pause time in minutes/hours (e.g., "42 dk" or "2 sa 15 dk").
 */
fun formatRemainingPause(remainingMs: Long, isEnglish: Boolean = false): String {
    val clamped = remainingMs.coerceAtLeast(0L)
    val totalMinutes = ((clamped + 59_999L) / 60_000L).coerceAtLeast(1L)
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (isEnglish) {
        when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            else -> "${minutes}m"
        }
    } else {
        when {
            hours > 0 && minutes > 0 -> "$hours sa $minutes dk"
            hours > 0 -> "$hours sa"
            else -> "$minutes dk"
        }
    }
}

/**
 * Computes the Unix ms timestamp of tomorrow at 08:00 in [timeZone] (or midnight + 1 day -> 00:00).
 * "Yarına kadar" pauses until 00:00 of the next local day.
 */
@OptIn(ExperimentalTime::class)
fun tomorrowMidnightMs(
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
): Long {
    val today = epochMsToLocalDateTime(nowMs, timeZone).date
    val tomorrow = LocalDate.fromEpochDays(today.toEpochDays() + 1)
    return tomorrow.atStartOfDayIn(timeZone).toEpochMilliseconds()
}

fun formatDecimalSeconds(ms: Long, isEnglish: Boolean = false): String {
    val tenths = (ms + 50L) / 100L
    val whole = tenths / 10L
    val frac = tenths % 10L
    val sep = if (isEnglish) '.' else ','
    return if (frac == 0L) "$whole" else "$whole$sep$frac"
}

/**
 * Masks a phone number for privacy display (e.g., "905551234567" -> "9055******67").
 */
fun maskPhone(raw: String): String {
    val digits = raw.trim()
    if (digits.length <= 6) return digits
    val prefix = digits.take(4)
    val suffix = digits.takeLast(2)
    val hiddenCount = (digits.length - 6).coerceAtLeast(3)
    return "$prefix${"*".repeat(hiddenCount)}$suffix"
}

fun stripJidDomain(jid: String): String = jid.substringBefore('@').ifBlank { jid }

fun Session.senderDisplayName(): String =
    normalizeDisplayText(senderTitle.orEmpty().ifBlank { senderName }.ifBlank { stripJidDomain(senderId) })

fun Session.chatDisplayName(): String =
    normalizeDisplayText(chatTitle.orEmpty().ifBlank { chatName }.ifBlank { stripJidDomain(chatId) })

/**
 * Short chat timestamp for list cards: "14:25" today, "Dün"/"Yesterday", otherwise "25 Kas".
 */
fun formatChatTime(
    epochMs: Long,
    nowMs: Long,
    timeZone: TimeZone = TimeZone.currentSystemDefault(),
    isEnglish: Boolean = false,
): String {
    val ldt = epochMsToLocalDateTime(epochMs, timeZone)
    val today = epochMsToLocalDateTime(nowMs, timeZone).date
    return when (today.toEpochDays() - ldt.date.toEpochDays()) {
        0L -> formatClockTime(epochMs, timeZone)
        1L -> if (isEnglish) "Yesterday" else "Dün"
        else -> {
            val month = if (isEnglish) MONTHS_EN_SHORT[ldt.month.ordinal] else MONTHS_TR_SHORT[ldt.month.ordinal]
            "${ldt.day} $month"
        }
    }
}

fun Session.liveDurationMs(nowMs: Long): Long =
    if (isOpen) (nowMs - startedAt).coerceAtLeast(0L) else typedMs.coerceAtLeast(0L)

/**
 * Minimal RFC-3986 percent encoder/decoder for navigation route parameters in commonMain.
 */
fun encodeRouteParam(value: String): String {
    val bytes = value.encodeToByteArray()
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        val isUnreserved = (c in 'a'.code..'z'.code) ||
            (c in 'A'.code..'Z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (isUnreserved) {
            sb.append(c.toChar())
        } else {
            sb.append('%')
            sb.append("0123456789ABCDEF"[c ushr 4])
            sb.append("0123456789ABCDEF"[c and 0x0F])
        }
    }
    return sb.toString()
}

fun decodeRouteParam(encoded: String): String {
    val rawBytes = encoded.encodeToByteArray()
    val out = ByteArray(rawBytes.size)
    var outIdx = 0
    var i = 0
    while (i < rawBytes.size) {
        if (rawBytes[i] == '%'.code.toByte() && i + 2 < rawBytes.size) {
            val hi = rawBytes[i + 1].toInt().toChar().digitToIntOrNull(16)
            val lo = rawBytes[i + 2].toInt().toChar().digitToIntOrNull(16)
            if (hi != null && lo != null) {
                out[outIdx++] = ((hi shl 4) or lo).toByte()
                i += 3
                continue
            }
        }
        out[outIdx++] = rawBytes[i]
        i++
    }
    return out.copyOf(outIdx).decodeToString()
}

/**
 * Parses `whowrites://contact/<id>` deep links, returning the decoded contact ID or null.
 */
fun parseDeepLinkContactId(uri: String?): String? {
    if (uri.isNullOrBlank()) return null
    val prefix = "whowrites://contact/"
    if (!uri.startsWith(prefix)) return null
    val rawId = uri.removePrefix(prefix).substringBefore('?').substringBefore('#').trim()
    if (rawId.isEmpty()) return null
    return decodeRouteParam(rawId)
}

/**
 * Converts a local file path returned by `data.export` into a `file://` URI targeting its parent folder.
 */
fun fileFolderUri(filePath: String): String {
    val normalized = filePath.trim().replace('\\', '/')
    val lastSlash = normalized.lastIndexOf('/')
    val folder = when {
        lastSlash < 0 -> "."
        lastSlash == 0 -> "/"
        lastSlash == 2 && normalized[1] == ':' -> normalized.substring(0, 3)
        else -> normalized.substring(0, lastSlash)
    }
    val encoded = encodeUriPath(folder)
    return if (encoded.startsWith('/')) "file://$encoded" else "file:///$encoded"
}

private fun encodeUriPath(path: String): String {
    val bytes = path.encodeToByteArray()
    val sb = StringBuilder(bytes.size)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        val safe = (c in 'a'.code..'z'.code) ||
            (c in 'A'.code..'Z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code ||
            c == '/'.code || c == ':'.code
        if (safe) {
            sb.append(c.toChar())
        } else {
            sb.append('%')
            sb.append("0123456789ABCDEF"[c ushr 4])
            sb.append("0123456789ABCDEF"[c and 0x0F])
        }
    }
    return sb.toString()
}
