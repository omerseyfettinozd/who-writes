//go:build windows

package winrt

import (
	"fmt"
	"syscall"
	"unsafe"

	"github.com/go-ole/go-ole"
)

// IReferenceDateTime represents Windows.Foundation.IReference<DateTime>.
type IReferenceDateTime struct {
	ole.IInspectable
}

type iPropertyValueStatics struct {
	ole.IInspectable
}

// iPropertyValueStaticsVtbl matches __x_ABI_CWindows_CFoundation_CIPropertyValueStaticsVtbl
// in windows.foundation.h (slots 6..21 through CreateDateTime).
type iPropertyValueStaticsVtbl struct {
	ole.IInspectableVtbl
	CreateEmpty       uintptr // slot 6
	CreateUInt8       uintptr // slot 7
	CreateInt16       uintptr // slot 8
	CreateUInt16      uintptr // slot 9
	CreateInt32       uintptr // slot 10
	CreateUInt32      uintptr // slot 11
	CreateInt64       uintptr // slot 12
	CreateUInt64      uintptr // slot 13
	CreateSingle      uintptr // slot 14
	CreateDouble      uintptr // slot 15
	CreateChar16      uintptr // slot 16
	CreateBoolean     uintptr // slot 17
	CreateString      uintptr // slot 18
	CreateInspectable uintptr // slot 19
	CreateGuid        uintptr // slot 20
	CreateDateTime    uintptr // slot 21
}

func (v *iPropertyValueStatics) vtable() *iPropertyValueStaticsVtbl {
	return (*iPropertyValueStaticsVtbl)(unsafe.Pointer(v.RawVTable))
}

func (v *iPropertyValueStatics) createDateTime(universalTime int64) (*ole.IInspectable, error) {
	var out *ole.IInspectable
	var hr uintptr
	if unsafe.Sizeof(uintptr(0)) == 8 {
		// 64-bit ABI (amd64/arm64): DateTime struct (single int64) fits in one register/slot.
		hr, _, _ = syscall.SyscallN(
			v.vtable().CreateDateTime,
			uintptr(unsafe.Pointer(v)),
			uintptr(uint64(universalTime)),
			uintptr(unsafe.Pointer(&out)),
		)
	} else {
		// 32-bit little-endian stdcall ABI (386/arm): 64-bit value passed as low, high words.
		lo := uint32(universalTime)
		hi := uint32(uint64(universalTime) >> 32)
		hr, _, _ = syscall.SyscallN(
			v.vtable().CreateDateTime,
			uintptr(unsafe.Pointer(v)),
			uintptr(lo),
			uintptr(hi),
			uintptr(unsafe.Pointer(&out)),
		)
	}
	if hresultFailed(hr) {
		return nil, hresultError("IPropertyValueStatics.CreateDateTime", hr)
	}
	if out == nil {
		return nil, fmt.Errorf("winrt: IPropertyValueStatics.CreateDateTime: returned nil value")
	}
	return out, nil
}

// NewDateTimeReference boxes a WinRT DateTime.UniversalTime value (100-ns ticks
// since 1601-01-01T00:00:00Z) into an IReference<DateTime>.
// The caller must call Release() on the returned reference.
func NewDateTimeReference(universalTime int64) (*IReferenceDateTime, error) {
	factoryIns, err := RoGetActivationFactory(ClassPropertyValue, iidIPropertyValueStatics)
	if err != nil {
		return nil, err
	}
	defer factoryIns.Release()

	factory := (*iPropertyValueStatics)(unsafe.Pointer(factoryIns))
	propVal, err := factory.createDateTime(universalTime)
	if err != nil {
		return nil, err
	}
	defer propVal.Release()

	ref, err := queryInterface[IReferenceDateTime](&propVal.IUnknown, iidIReferenceDateTime)
	if err != nil {
		return nil, err
	}
	return ref, nil
}
