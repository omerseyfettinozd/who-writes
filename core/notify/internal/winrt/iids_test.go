package winrt

import (
	"crypto/sha1"
	"fmt"
	"strings"
	"testing"

	"github.com/go-ole/go-ole"
)

func TestIIDsValid(t *testing.T) {
	iids := map[string]string{
		"IXmlDocument":                     IIDStringIXmlDocument,
		"IXmlDocumentIO":                   IIDStringIXmlDocumentIO,
		"IPropertyValueStatics":            IIDStringIPropertyValueStatics,
		"IReference<DateTime>":             IIDStringIReferenceDateTime,
		"IToastNotificationFactory":        IIDStringIToastNotificationFactory,
		"IToastNotification":               IIDStringIToastNotification,
		"IToastNotification2":              IIDStringIToastNotification2,
		"IToastNotificationManagerStatics": IIDStringIToastNotificationManagerStatics,
		"IToastNotificationManagerStat2":   IIDStringIToastNotificationManagerStat2,
		"IToastNotifier":                   IIDStringIToastNotifier,
		"IToastNotificationHistory":        IIDStringIToastNotificationHistory,
	}
	for name, raw := range iids {
		g := ole.NewGUID(raw)
		if g == nil {
			t.Fatalf("%s: ole.NewGUID(%q) returned nil", name, raw)
		}
		if !strings.EqualFold(g.String(), raw) {
			t.Errorf("%s: round-trip = %q, want %q", name, g.String(), raw)
		}
	}
}

// TestIReferenceDateTimeParameterizedIID independently derives the WinRT
// parameterized IID for Windows.Foundation.IReference<Windows.Foundation.DateTime>
// per Microsoft WinRT PIID specification (RFC 4122 UUIDv5 using namespace
// {11f47ad5-7b73-42c0-abae-878b1e16adee}).
func TestIReferenceDateTimeParameterizedIID(t *testing.T) {
	// WinRT parameterized interface namespace {11f47ad5-7b73-42c0-abae-878b1e16adee} in big-endian bytes.
	namespace := [16]byte{
		0x11, 0xf4, 0x7a, 0xd5,
		0x7b, 0x73,
		0x42, 0xc0,
		0xab, 0xae,
		0x87, 0x8b, 0x1e, 0x16, 0xad, 0xee,
	}
	const sig = "pinterface({61c17706-2d65-11e0-9ae8-d48564015472};struct(Windows.Foundation.DateTime;i8))"

	h := sha1.New()
	_, _ = h.Write(namespace[:])
	_, _ = h.Write([]byte(sig))
	sum := h.Sum(nil)

	sum[6] = (sum[6] & 0x0f) | 0x50 // version 5
	sum[8] = (sum[8] & 0x3f) | 0x80 // RFC 4122 variant

	derived := fmt.Sprintf("{%02x%02x%02x%02x-%02x%02x-%02x%02x-%02x%02x-%02x%02x%02x%02x%02x%02x}",
		sum[0], sum[1], sum[2], sum[3],
		sum[4], sum[5],
		sum[6], sum[7],
		sum[8], sum[9],
		sum[10], sum[11], sum[12], sum[13], sum[14], sum[15],
	)

	if derived != IIDStringIReferenceDateTime {
		t.Fatalf("derived IReference<DateTime> IID = %s, want %s", derived, IIDStringIReferenceDateTime)
	}
}
