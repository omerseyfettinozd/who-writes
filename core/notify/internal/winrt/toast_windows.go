//go:build windows

package winrt

import (
	"fmt"
	"syscall"
	"unsafe"

	"github.com/go-ole/go-ole"
)

// --- IToastNotificationFactory ---

type iToastNotificationFactory struct {
	ole.IInspectable
}

type iToastNotificationFactoryVtbl struct {
	ole.IInspectableVtbl
	CreateToastNotification uintptr // slot 6
}

func (v *iToastNotificationFactory) vtable() *iToastNotificationFactoryVtbl {
	return (*iToastNotificationFactoryVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotificationFactory) createToastNotification(content *XmlDocument) (*iToastNotification, error) {
	var out *iToastNotification
	hr, _, _ := syscall.SyscallN(
		v.vtable().CreateToastNotification,
		uintptr(unsafe.Pointer(v)),
		uintptr(unsafe.Pointer(content)),
		uintptr(unsafe.Pointer(&out)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("IToastNotificationFactory.CreateToastNotification", hr)
	}
	if out == nil {
		return nil, fmt.Errorf("winrt: IToastNotificationFactory.CreateToastNotification: returned nil toast")
	}
	return out, nil
}

// --- IToastNotification ---

type iToastNotification struct {
	ole.IInspectable
}

type iToastNotificationVtbl struct {
	ole.IInspectableVtbl
	GetContent        uintptr // slot 6
	PutExpirationTime uintptr // slot 7
	GetExpirationTime uintptr // slot 8
	AddDismissed      uintptr // slot 9
	RemoveDismissed   uintptr // slot 10
	AddActivated      uintptr // slot 11
	RemoveActivated   uintptr // slot 12
	AddFailed         uintptr // slot 13
	RemoveFailed      uintptr // slot 14
}

func (v *iToastNotification) vtable() *iToastNotificationVtbl {
	return (*iToastNotificationVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotification) putExpirationTime(ref *IReferenceDateTime) error {
	hr, _, _ := syscall.SyscallN(
		v.vtable().PutExpirationTime,
		uintptr(unsafe.Pointer(v)),
		uintptr(unsafe.Pointer(ref)),
	)
	if hresultFailed(hr) {
		return hresultError("IToastNotification.put_ExpirationTime", hr)
	}
	return nil
}

// --- IToastNotification2 ---

type iToastNotification2 struct {
	ole.IInspectable
}

type iToastNotification2Vtbl struct {
	ole.IInspectableVtbl
	PutTag           uintptr // slot 6
	GetTag           uintptr // slot 7
	PutGroup         uintptr // slot 8
	GetGroup         uintptr // slot 9
	PutSuppressPopup uintptr // slot 10
	GetSuppressPopup uintptr // slot 11
}

func (v *iToastNotification2) vtable() *iToastNotification2Vtbl {
	return (*iToastNotification2Vtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotification2) putTag(tag string) error {
	hTag, err := NewHString(tag)
	if err != nil {
		return err
	}
	defer DeleteHString(hTag)

	hr, _, _ := syscall.SyscallN(
		v.vtable().PutTag,
		uintptr(unsafe.Pointer(v)),
		uintptr(hTag),
	)
	if hresultFailed(hr) {
		return hresultError("IToastNotification2.put_Tag", hr)
	}
	return nil
}

func (v *iToastNotification2) putGroup(group string) error {
	hGroup, err := NewHString(group)
	if err != nil {
		return err
	}
	defer DeleteHString(hGroup)

	hr, _, _ := syscall.SyscallN(
		v.vtable().PutGroup,
		uintptr(unsafe.Pointer(v)),
		uintptr(hGroup),
	)
	if hresultFailed(hr) {
		return hresultError("IToastNotification2.put_Group", hr)
	}
	return nil
}

// --- IToastNotificationManagerStatics ---

type iToastNotificationManagerStatics struct {
	ole.IInspectable
}

type iToastNotificationManagerStaticsVtbl struct {
	ole.IInspectableVtbl
	CreateToastNotifier       uintptr // slot 6
	CreateToastNotifierWithId uintptr // slot 7
	GetTemplateContent        uintptr // slot 8
}

func (v *iToastNotificationManagerStatics) vtable() *iToastNotificationManagerStaticsVtbl {
	return (*iToastNotificationManagerStaticsVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotificationManagerStatics) createToastNotifierWithId(appID string) (*iToastNotifier, error) {
	hAppID, err := NewHString(appID)
	if err != nil {
		return nil, err
	}
	defer DeleteHString(hAppID)

	var out *iToastNotifier
	hr, _, _ := syscall.SyscallN(
		v.vtable().CreateToastNotifierWithId,
		uintptr(unsafe.Pointer(v)),
		uintptr(hAppID),
		uintptr(unsafe.Pointer(&out)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("IToastNotificationManagerStatics.CreateToastNotifierWithId", hr)
	}
	if out == nil {
		return nil, fmt.Errorf("winrt: IToastNotificationManagerStatics.CreateToastNotifierWithId: returned nil notifier")
	}
	return out, nil
}

// --- IToastNotificationManagerStatics2 ---

type iToastNotificationManagerStatics2 struct {
	ole.IInspectable
}

type iToastNotificationManagerStatics2Vtbl struct {
	ole.IInspectableVtbl
	GetHistory uintptr // slot 6
}

func (v *iToastNotificationManagerStatics2) vtable() *iToastNotificationManagerStatics2Vtbl {
	return (*iToastNotificationManagerStatics2Vtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotificationManagerStatics2) getHistory() (*iToastNotificationHistory, error) {
	var out *iToastNotificationHistory
	hr, _, _ := syscall.SyscallN(
		v.vtable().GetHistory,
		uintptr(unsafe.Pointer(v)),
		uintptr(unsafe.Pointer(&out)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("IToastNotificationManagerStatics2.get_History", hr)
	}
	if out == nil {
		return nil, fmt.Errorf("winrt: IToastNotificationManagerStatics2.get_History: returned nil history")
	}
	return out, nil
}

// --- IToastNotifier ---

type iToastNotifier struct {
	ole.IInspectable
}

type iToastNotifierVtbl struct {
	ole.IInspectableVtbl
	Show                           uintptr // slot 6
	Hide                           uintptr // slot 7
	GetSetting                     uintptr // slot 8
	AddToSchedule                  uintptr // slot 9
	RemoveFromSchedule             uintptr // slot 10
	GetScheduledToastNotifications uintptr // slot 11
}

func (v *iToastNotifier) vtable() *iToastNotifierVtbl {
	return (*iToastNotifierVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotifier) show(toast *iToastNotification) error {
	hr, _, _ := syscall.SyscallN(
		v.vtable().Show,
		uintptr(unsafe.Pointer(v)),
		uintptr(unsafe.Pointer(toast)),
	)
	if hresultFailed(hr) {
		return hresultError("IToastNotifier.Show", hr)
	}
	return nil
}

// --- IToastNotificationHistory ---

type iToastNotificationHistory struct {
	ole.IInspectable
}

type iToastNotificationHistoryVtbl struct {
	ole.IInspectableVtbl
	RemoveGroup            uintptr // slot 6
	RemoveGroupWithId      uintptr // slot 7
	RemoveGroupedTagWithId uintptr // slot 8
	RemoveGroupedTag       uintptr // slot 9
	Remove                 uintptr // slot 10
	Clear                  uintptr // slot 11
	ClearWithId            uintptr // slot 12
}

func (v *iToastNotificationHistory) vtable() *iToastNotificationHistoryVtbl {
	return (*iToastNotificationHistoryVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iToastNotificationHistory) removeGroupedTagWithId(tag, group, appID string) error {
	hTag, err := NewHString(tag)
	if err != nil {
		return err
	}
	defer DeleteHString(hTag)

	hGroup, err := NewHString(group)
	if err != nil {
		return err
	}
	defer DeleteHString(hGroup)

	hAppID, err := NewHString(appID)
	if err != nil {
		return err
	}
	defer DeleteHString(hAppID)

	hr, _, _ := syscall.SyscallN(
		v.vtable().RemoveGroupedTagWithId,
		uintptr(unsafe.Pointer(v)),
		uintptr(hTag),
		uintptr(hGroup),
		uintptr(hAppID),
	)
	if hresultFailed(hr) {
		return hresultError("IToastNotificationHistory.RemoveGroupedTagWithId", hr)
	}
	return nil
}

// ShowToast constructs and displays a Windows ToastNotification with optional
// Tag, Group, and ExpirationTime (WinRT DateTime.UniversalTime ticks).
// Calling ShowToast with an existing (tag, group, appID) atomically replaces
// the previous toast in Action Center.
//
// Must be called on a thread initialized via RoInitialize.
func ShowToast(appID, xmlContent, tag, group string, expireUniversalTime *int64) error {
	doc, err := NewXmlDocument(xmlContent)
	if err != nil {
		return err
	}
	defer doc.Release()

	factoryIns, err := RoGetActivationFactory(ClassToastNotification, iidIToastNotificationFactory)
	if err != nil {
		return err
	}
	defer factoryIns.Release()

	factory := (*iToastNotificationFactory)(unsafe.Pointer(factoryIns))
	toast, err := factory.createToastNotification(doc)
	if err != nil {
		return err
	}
	defer toast.Release()

	if tag != "" || group != "" {
		toast2, err := queryInterface[iToastNotification2](&toast.IUnknown, iidIToastNotification2)
		if err != nil {
			return err
		}
		defer toast2.Release()

		if tag != "" {
			if err := toast2.putTag(tag); err != nil {
				return err
			}
		}
		if group != "" {
			if err := toast2.putGroup(group); err != nil {
				return err
			}
		}
	}

	if expireUniversalTime != nil {
		ref, err := NewDateTimeReference(*expireUniversalTime)
		if err != nil {
			return err
		}
		defer ref.Release()

		if err := toast.putExpirationTime(ref); err != nil {
			return err
		}
	}

	mgrIns, err := RoGetActivationFactory(ClassToastNotificationManager, iidIToastNotificationManagerStatics)
	if err != nil {
		return err
	}
	defer mgrIns.Release()

	mgr := (*iToastNotificationManagerStatics)(unsafe.Pointer(mgrIns))
	notifier, err := mgr.createToastNotifierWithId(appID)
	if err != nil {
		return err
	}
	defer notifier.Release()

	return notifier.show(toast)
}

// RemoveToast removes a toast matching (tag, group, appID) from Action Center
// via ToastNotificationManager.History.Remove(tag, group, appID).
//
// Must be called on a thread initialized via RoInitialize.
func RemoveToast(appID, tag, group string) error {
	if tag == "" {
		return nil
	}
	mgrIns, err := RoGetActivationFactory(ClassToastNotificationManager, iidIToastNotificationManagerStat2)
	if err != nil {
		return err
	}
	defer mgrIns.Release()

	mgr2 := (*iToastNotificationManagerStatics2)(unsafe.Pointer(mgrIns))
	history, err := mgr2.getHistory()
	if err != nil {
		return err
	}
	defer history.Release()

	return history.removeGroupedTagWithId(tag, group, appID)
}
