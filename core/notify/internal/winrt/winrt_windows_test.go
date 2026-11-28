//go:build windows

package winrt

import (
	"testing"
	"unsafe"
)

// TestVTableSlotOffsets verifies that every COM/WinRT vtable method slot matches
// the exact C ABI slot index from windows.foundation.h, windows.data.xml.dom.h,
// and windows.ui.notifications.h.
func TestVTableSlotOffsets(t *testing.T) {
	ptrSize := unsafe.Sizeof(uintptr(0))
	check := func(name string, offset uintptr, wantSlot uintptr) {
		t.Helper()
		if offset/ptrSize != wantSlot {
			t.Errorf("%s slot = %d, want %d", name, offset/ptrSize, wantSlot)
		}
	}

	var xmlIO iXmlDocumentIOVtbl
	check("IXmlDocumentIO.LoadXml", unsafe.Offsetof(xmlIO.LoadXml), 6)

	var propStatics iPropertyValueStaticsVtbl
	check("IPropertyValueStatics.CreateEmpty", unsafe.Offsetof(propStatics.CreateEmpty), 6)
	check("IPropertyValueStatics.CreateInspectable", unsafe.Offsetof(propStatics.CreateInspectable), 19)
	check("IPropertyValueStatics.CreateGuid", unsafe.Offsetof(propStatics.CreateGuid), 20)
	check("IPropertyValueStatics.CreateDateTime", unsafe.Offsetof(propStatics.CreateDateTime), 21)

	var toastFactory iToastNotificationFactoryVtbl
	check("IToastNotificationFactory.CreateToastNotification", unsafe.Offsetof(toastFactory.CreateToastNotification), 6)

	var toast iToastNotificationVtbl
	check("IToastNotification.GetContent", unsafe.Offsetof(toast.GetContent), 6)
	check("IToastNotification.PutExpirationTime", unsafe.Offsetof(toast.PutExpirationTime), 7)

	var toast2 iToastNotification2Vtbl
	check("IToastNotification2.PutTag", unsafe.Offsetof(toast2.PutTag), 6)
	check("IToastNotification2.PutGroup", unsafe.Offsetof(toast2.PutGroup), 8)

	var mgrStatics iToastNotificationManagerStaticsVtbl
	check("IToastNotificationManagerStatics.CreateToastNotifier", unsafe.Offsetof(mgrStatics.CreateToastNotifier), 6)
	check("IToastNotificationManagerStatics.CreateToastNotifierWithId", unsafe.Offsetof(mgrStatics.CreateToastNotifierWithId), 7)

	var mgrStatics2 iToastNotificationManagerStatics2Vtbl
	check("IToastNotificationManagerStatics2.GetHistory", unsafe.Offsetof(mgrStatics2.GetHistory), 6)

	var notifier iToastNotifierVtbl
	check("IToastNotifier.Show", unsafe.Offsetof(notifier.Show), 6)

	var history iToastNotificationHistoryVtbl
	check("IToastNotificationHistory.RemoveGroup", unsafe.Offsetof(history.RemoveGroup), 6)
	check("IToastNotificationHistory.RemoveGroupWithId", unsafe.Offsetof(history.RemoveGroupWithId), 7)
	check("IToastNotificationHistory.RemoveGroupedTagWithId", unsafe.Offsetof(history.RemoveGroupedTagWithId), 8)
}
