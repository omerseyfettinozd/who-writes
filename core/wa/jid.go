package wa

import (
	"context"
	"regexp"
	"strings"

	"go.mau.fi/whatsmeow/types"
)

var jidPhonePattern = regexp.MustCompile(`\b\d{8,15}(?:[.:]\d+)*@(?:s\.whatsapp\.net|c\.us)\b`)

// lidStoreLookup resolves a LID JID to a PN JID via whatsmeow's LID store.
type lidStoreLookup func(ctx context.Context, lid types.JID) (types.JID, error)

func isPNServer(server string) bool {
	return server == types.DefaultUserServer || server == types.LegacyUserServer
}

func isLIDServer(server string) bool {
	return server == types.HiddenUserServer || server == types.HostedLIDServer
}

func canonicalPN(j types.JID) string {
	j = j.ToNonAD()
	if j.User == "" {
		return ""
	}
	return types.NewJID(j.User, types.DefaultUserServer).String()
}

func canonicalLID(j types.JID) types.JID {
	j = j.ToNonAD()
	if j.User == "" {
		return types.EmptyJID
	}
	return types.NewJID(j.User, types.HiddenUserServer)
}

// normalizeJID resolves a WhatsApp user address according to ARCHITECTURE §4:
// primary PN -> alt PN -> Store.LIDs.GetPNForLID -> LIDCache -> LID.
// Device/agent suffixes are always stripped via ToNonAD().
// Whenever a LID<->PN pair is observed or resolved, it is stored in cache.
func normalizeJID(ctx context.Context, primary, alt types.JID, waLIDs lidStoreLookup, cache LIDCache) (canonical string, lid string) {
	primary = primary.ToNonAD()
	alt = alt.ToNonAD()

	if !primary.IsEmpty() && isPNServer(primary.Server) {
		pn := canonicalPN(primary)
		if !alt.IsEmpty() && isLIDServer(alt.Server) {
			lidJID := canonicalLID(alt)
			if !lidJID.IsEmpty() {
				lid = lidJID.String()
				if cache != nil && pn != "" {
					_ = cache.PutLIDMapping(ctx, lid, pn)
				}
			}
		}
		return pn, lid
	}

	if !alt.IsEmpty() && isPNServer(alt.Server) {
		pn := canonicalPN(alt)
		if !primary.IsEmpty() && isLIDServer(primary.Server) {
			lidJID := canonicalLID(primary)
			if !lidJID.IsEmpty() {
				lid = lidJID.String()
				if cache != nil && pn != "" {
					_ = cache.PutLIDMapping(ctx, lid, pn)
				}
			}
		}
		return pn, lid
	}

	var lidJID types.JID
	switch {
	case !primary.IsEmpty() && isLIDServer(primary.Server):
		lidJID = canonicalLID(primary)
	case !alt.IsEmpty() && isLIDServer(alt.Server):
		lidJID = canonicalLID(alt)
	}

	if !lidJID.IsEmpty() {
		lidStr := lidJID.String()
		if waLIDs != nil {
			if pnJID, err := waLIDs(ctx, lidJID); err == nil && !pnJID.IsEmpty() && isPNServer(pnJID.Server) {
				pn := canonicalPN(pnJID)
				if pn != "" {
					if cache != nil {
						_ = cache.PutLIDMapping(ctx, lidStr, pn)
					}
					return pn, lidStr
				}
			}
		}
		if cache != nil {
			if pnStr, ok, err := cache.ResolveLID(ctx, lidStr); err == nil && ok && pnStr != "" {
				if parsed, err := types.ParseJID(pnStr); err == nil && !parsed.IsEmpty() && isPNServer(parsed.Server) {
					return canonicalPN(parsed), lidStr
				}
				return pnStr, lidStr
			}
		}
		return lidStr, lidStr
	}

	if !primary.IsEmpty() {
		return primary.String(), ""
	}
	if !alt.IsEmpty() {
		return alt.String(), ""
	}
	return "", ""
}

// maskPhonesInText replaces phone-based WhatsApp JIDs inside free-form log
// messages with masked equivalents so raw phone numbers never leak to logs.
func maskPhonesInText(s string) string {
	if !strings.Contains(s, "@") {
		return s
	}
	return jidPhonePattern.ReplaceAllStringFunc(s, func(match string) string {
		if parsed, err := types.ParseJID(match); err == nil && !parsed.IsEmpty() {
			return maskPhone(parsed.ToNonAD().String())
		}
		return maskPhone(match)
	})
}

// maskPhone masks phone numbers or user parts of JIDs for privacy in logs
// (e.g. "905551234512" -> "9055*****12", "905551234512@s.whatsapp.net" -> "9055*****12@s.whatsapp.net").
func maskPhone(s string) string {
	if s == "" {
		return ""
	}
	user := s
	suffix := ""
	if at := strings.IndexByte(s, '@'); at >= 0 {
		user = s[:at]
		suffix = s[at:]
	}
	if len(user) <= 4 {
		return "****" + suffix
	}
	if len(user) <= 6 {
		return user[:2] + "****" + user[len(user)-1:] + suffix
	}
	return user[:4] + strings.Repeat("*", len(user)-6) + user[len(user)-2:] + suffix
}
