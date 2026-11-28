package io.whowrites.util

import io.whowrites.model.Contact

/**
 * Client-side fallback for DESIGN v2.1 §B when the core did not supply a `title`/`subtitle`
 * (for example a contact reached through a deep link). The core is the single source of truth
 * for rehber cards; this only mirrors the rule for [Contact] payloads.
 */
data class IdentityText(
    val title: String,
    val subtitle: String,
    val isSaved: Boolean,
)

/** pushName that is only whitespace / punctuation / a single non-emoji character is ignored (§B). */
fun isMeaningfulPushName(value: String?): Boolean {
    val v = value?.trim().orEmpty()
    if (v.isEmpty()) return false
    if (v.all { !it.isLetterOrDigit() && !it.isHighSurrogate() && !it.isLowSurrogate() && it.category != CharCategory.OTHER_SYMBOL }) {
        return false
    }
    return true
}

/** Groups digits for display: "905551234567" -> "+90 555 123 45 67". */
fun formatPhoneInternational(raw: String?): String {
    val digits = raw.orEmpty().filter { it.isDigit() }
    if (digits.isEmpty()) return ""
    return when {
        digits.startsWith("90") && digits.length == 12 ->
            "+90 ${digits.substring(2, 5)} ${digits.substring(5, 8)} ${digits.substring(8, 10)} ${digits.substring(10)}"
        digits.startsWith("1") && digits.length == 11 ->
            "+1 ${digits.substring(1, 4)} ${digits.substring(4, 7)} ${digits.substring(7)}"
        else -> "+" + digits.chunked(3).joinToString(" ")
    }
}

fun Contact.fallbackIdentity(): IdentityText {
    val phoneText = formatPhoneInternational(phone)
    if (isGroup) {
        val t = name.ifBlank { pushName.orEmpty() }.ifBlank { stripJidDomain(id) }
        return IdentityText(t, "", isSaved = true)
    }
    if (name.isNotBlank()) return IdentityText(name, phoneText, isSaved = true)
    if (isMeaningfulPushName(pushName)) return IdentityText("~ ${pushName!!.trim()}", phoneText, isSaved = false)
    if (phoneText.isNotEmpty()) return IdentityText(phoneText, "", isSaved = false)
    return IdentityText(stripJidDomain(id), "", isSaved = false)
}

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
