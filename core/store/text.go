package store

import (
	"strings"
	"unicode"
)

// foldSearch normalizes text for accent-insensitive, Turkish-aware substring
// matching (e.g. "Şükrü" -> "sukru", "IŞIK" <-> "ışık" -> "isik").
func foldSearch(s string) string {
	var b strings.Builder
	b.Grow(len(s))
	lastSpace := true

	for _, r := range s {
		if unicode.Is(unicode.Mn, r) {
			// Skip combining diacritical marks (e.g. NFD dot above, cedilla, umlaut).
			continue
		}
		if unicode.IsSpace(r) {
			if !lastSpace {
				b.WriteByte(' ')
				lastSpace = true
			}
			continue
		}
		lastSpace = false
		switch r {
		case 'I', 'İ', 'ı', 'i', 'Í', 'Ì', 'Î', 'Ï', 'í', 'ì', 'î', 'ï':
			b.WriteByte('i')
		case 'Ş', 'ş', 'Š', 'š', 'Ś', 'ś':
			b.WriteByte('s')
		case 'Ğ', 'ğ':
			b.WriteByte('g')
		case 'Ü', 'ü', 'Ú', 'Ù', 'Û', 'ú', 'ù', 'û':
			b.WriteByte('u')
		case 'Ö', 'ö', 'Ó', 'Ò', 'Ô', 'Õ', 'Ø', 'ó', 'ò', 'ô', 'õ', 'ø':
			b.WriteByte('o')
		case 'Ç', 'ç', 'Ć', 'ć', 'Č', 'č':
			b.WriteByte('c')
		case 'Á', 'À', 'Â', 'Ä', 'Ã', 'Å', 'á', 'à', 'â', 'ä', 'ã', 'å':
			b.WriteByte('a')
		case 'É', 'È', 'Ê', 'Ë', 'é', 'è', 'ê', 'ë':
			b.WriteByte('e')
		case 'Ñ', 'ñ':
			b.WriteByte('n')
		case 'Ý', 'Ÿ', 'ý', 'ÿ':
			b.WriteByte('y')
		case 'Ž', 'ž', 'Ź', 'ź', 'Ż', 'ż':
			b.WriteByte('z')
		case 'Ł', 'ł':
			b.WriteByte('l')
		case 'ß':
			b.WriteString("ss")
		default:
			b.WriteRune(unicode.ToLower(r))
		}
	}
	return strings.TrimSpace(b.String())
}

// escapeLike escapes SQL LIKE wildcards using '\' as the escape character.
func escapeLike(s string) string {
	r := strings.NewReplacer(`\`, `\\`, `%`, `\%`, `_`, `\_`)
	return r.Replace(s)
}

func likePattern(query string) string {
	return "%" + escapeLike(foldSearch(query)) + "%"
}

func buildSearchName(jid, name, pushName string) string {
	parts := make([]string, 0, 4)
	if n := strings.TrimSpace(name); n != "" {
		parts = append(parts, n)
	}
	if p := strings.TrimSpace(pushName); p != "" {
		parts = append(parts, p)
	}
	if !strings.HasSuffix(jid, "@lid") && !strings.HasSuffix(jid, "@g.us") {
		if user := jidUser(jid); user != "" {
			parts = append(parts, user)
			if formatted := formatPhone(jid); formatted != "" && formatted != user {
				parts = append(parts, formatted)
			}
		}
	}
	return foldSearch(strings.Join(parts, " "))
}

func jidUser(jid string) string {
	user := jid
	if at := strings.IndexByte(user, '@'); at >= 0 {
		user = user[:at]
	}
	if colon := strings.IndexByte(user, ':'); colon >= 0 {
		user = user[:colon]
	}
	return user
}

func isAllDigits(s string) bool {
	if s == "" {
		return false
	}
	for i := 0; i < len(s); i++ {
		if s[i] < '0' || s[i] > '9' {
			return false
		}
	}
	return true
}

// formatPhone formats a phone-number JID user part. Turkish 12-digit numbers
// ("90" + 10 digits) use "+90 5xx xxx xx xx"; other numeric JIDs use "+<digits>".
func formatPhone(jid string) string {
	if jid == "" || strings.HasSuffix(jid, "@lid") || strings.HasSuffix(jid, "@g.us") {
		return ""
	}
	user := jidUser(jid)
	if !isAllDigits(user) {
		return ""
	}
	if len(user) == 12 && strings.HasPrefix(user, "90") {
		return "+90 " + user[2:5] + " " + user[5:8] + " " + user[8:10] + " " + user[10:12]
	}
	return "+" + user
}

// displayName resolves a human-readable label for a JID:
// contact name -> push name -> formatted phone -> "Bilinmeyen" for LIDs.
func displayName(jid, name, pushName string) string {
	if n := strings.TrimSpace(name); n != "" {
		return n
	}
	if p := strings.TrimSpace(pushName); p != "" {
		return p
	}
	if strings.HasSuffix(jid, "@lid") {
		return "Bilinmeyen"
	}
	if phone := formatPhone(jid); phone != "" {
		return phone
	}
	if user := jidUser(jid); user != "" {
		return user
	}
	return jid
}
