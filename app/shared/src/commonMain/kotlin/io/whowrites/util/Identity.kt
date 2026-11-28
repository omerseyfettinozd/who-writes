package io.whowrites.util

/** Digits-only phone suitable for `https://wa.me/<digits>`, or null when unknown. */
fun whatsAppDigits(phone: String?): String? =
    phone.orEmpty().filter { it.isDigit() }.takeIf { it.length >= 5 }

/**
 * Avatar glyph per §B: first letter/digit (or the emoji itself); null means "show PersonOutline".
 */
fun avatarGlyphFor(title: String): String? {
    val t = title.trim().trimStart('~', ' ')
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
