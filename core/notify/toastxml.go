package notify

import (
	"bytes"
	"crypto/sha256"
	"encoding/hex"
	"encoding/xml"
	"fmt"
	"time"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	windowsAppID       = "WhoWrites"
	windowsDisplayName = "Who Writes"
	windowsToastGroup  = "whowrites"
	windowsTypingTTL   = 30 * time.Second

	// windowsEpochDiffSec is the number of seconds between the Windows FILETIME
	// epoch (1601-01-01T00:00:00Z) and the Unix epoch (1970-01-01T00:00:00Z).
	windowsEpochDiffSec int64 = 11644473600
	ticksPerSecond      int64 = 10_000_000
)

// toastSpec is the platform-neutral payload passed to the Windows WinRT toast backend.
type toastSpec struct {
	XML      string
	Tag      string
	Group    string
	ExpireAt *time.Time
}

// toastTag hashes a notification key into a deterministic Windows toast Tag.
// Returns an empty string for an empty key.
//
// The result is 16 lowercase hex characters (64 bits of SHA-256), which satisfies
// both the modern 64-character Tag limit (Windows 10 1703+) and the legacy
// 16-character limit on earlier Windows 10 builds.
func toastTag(key string) string {
	if key == "" {
		return ""
	}
	sum := sha256.Sum256([]byte(key))
	return hex.EncodeToString(sum[:8])
}

// toastExpiration returns the toast ExpirationTime for kind relative to now.
// Typing notifications expire after 30 seconds; ghost and health notifications
// have no expiration so they remain visible in Action Center until dismissed.
func toastExpiration(kind string, now time.Time) *time.Time {
	if kind != model.KindTyping {
		return nil
	}
	exp := now.Add(windowsTypingTTL)
	return &exp
}

// timeToWinRTDateTime converts t to Windows.Foundation.DateTime.UniversalTime
// (100-nanosecond intervals since 1601-01-01T00:00:00Z).
func timeToWinRTDateTime(t time.Time) int64 {
	u := t.UTC()
	return (u.Unix()+windowsEpochDiffSec)*ticksPerSecond + int64(u.Nanosecond()/100)
}

// buildToastXML builds a Windows ToastGeneric XML document for n.
// All text and attribute values are XML-escaped via encoding/xml.
func buildToastXML(n model.Notification, iconPath string) (string, error) {
	var buf bytes.Buffer
	buf.WriteString(`<toast duration="short"><visual><binding template="ToastGeneric">`)

	if iconPath != "" {
		buf.WriteString(`<image placement="appLogoOverride" src="`)
		if err := xml.EscapeText(&buf, []byte(iconPath)); err != nil {
			return "", fmt.Errorf("notify: escape toast icon path: %w", err)
		}
		buf.WriteString(`"/>`)
	}

	if n.Title != "" {
		buf.WriteString(`<text>`)
		if err := xml.EscapeText(&buf, []byte(n.Title)); err != nil {
			return "", fmt.Errorf("notify: escape toast title: %w", err)
		}
		buf.WriteString(`</text>`)
	}

	if n.Body != "" {
		buf.WriteString(`<text>`)
		if err := xml.EscapeText(&buf, []byte(n.Body)); err != nil {
			return "", fmt.Errorf("notify: escape toast body: %w", err)
		}
		buf.WriteString(`</text>`)
	}

	buf.WriteString(`</binding></visual>`)

	if n.Silent {
		buf.WriteString(`<audio silent="true"/>`)
	}

	buf.WriteString(`</toast>`)
	return buf.String(), nil
}

// buildToastSpec constructs the full Windows toast specification for n at time now.
func buildToastSpec(n model.Notification, iconPath string, now time.Time) (toastSpec, error) {
	xmlStr, err := buildToastXML(n, iconPath)
	if err != nil {
		return toastSpec{}, err
	}
	tag := toastTag(n.Key)
	group := ""
	if tag != "" {
		group = windowsToastGroup
	}
	return toastSpec{
		XML:      xmlStr,
		Tag:      tag,
		Group:    group,
		ExpireAt: toastExpiration(n.Kind, now),
	}, nil
}
