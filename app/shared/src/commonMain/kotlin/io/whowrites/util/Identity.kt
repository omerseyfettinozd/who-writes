package io.whowrites.util

/**
 * Normalizes problematic Unicode hyphen/space variants (`U+2011`, `U+2010`, `U+00AD` -> `-`,
 * `U+00A0` -> ` `) before display so bundled fonts never render missing-glyph boxes.
 */
fun normalizeDisplayText(text: String): String {
    if (text.isEmpty()) return text
    var changed = false
    for (ch in text) {
        if (ch == '\u2011' || ch == '\u2010' || ch == '\u00AD' || ch == '\u00A0') {
            changed = true
            break
        }
    }
    if (!changed) return text
    val sb = StringBuilder(text.length)
    for (ch in text) {
        when (ch) {
            '\u2011', '\u2010', '\u00AD' -> sb.append('-')
            '\u00A0' -> sb.append(' ')
            else -> sb.append(ch)
        }
    }
    return sb.toString()
}

/** Digits-only phone suitable for `https://wa.me/<digits>`, or null when unknown. */
fun whatsAppDigits(phone: String?): String? =
    phone.orEmpty().filter { it.isDigit() }.takeIf { it.length >= 5 }

/**
 * Extracts digits-only phone from a WhatsApp JID, returning null for LIDs and group JIDs
 * which do not represent phone numbers.
 */
fun phoneDigitsFromJid(jid: String?): String? {
    val raw = jid?.trim().orEmpty()
    if (raw.isEmpty()) return null
    if (raw.endsWith("@lid") || raw.endsWith("@hosted.lid") || raw.endsWith("@g.us")) {
        return null
    }
    val user = raw.substringBefore('@').substringBefore(':')
    if (user.length < 5 || user.any { !it.isDigit() }) return null
    return user
}

/**
 * Avatar glyph per §B: first letter/digit (or the emoji itself); null means "show PersonOutline".
 */
fun avatarGlyphFor(title: String): String? {
    val t = normalizeDisplayText(title).trim().trimStart('~', ' ')
    if (t.isEmpty() || t.startsWith("+")) return null
    var i = 0
    while (i < t.length) {
        val c = t[i]
        when {
            c.isHighSurrogate() && i + 1 < t.length -> return t.substring(i, i + 2)
            c.isLetterOrDigit() -> return c.uppercaseChar().toString()
            c.category == CharCategory.OTHER_SYMBOL -> return c.toString()
        }
        i++
    }
    return null
}
