//go:build windows

package winrt

import (
	"fmt"
	"runtime"
	"syscall"
	"unicode/utf16"
	"unsafe"

	"github.com/go-ole/go-ole"
	"golang.org/x/sys/windows"
)

const (
	// RoInitSinglethreaded initializes the calling thread for STA WinRT calls.
	RoInitSinglethreaded uint32 = 0
	// RoInitMultithreaded initializes the calling thread for MTA WinRT calls.
	RoInitMultithreaded uint32 = 1

	hresultSOK            uint32 = 0x00000000
	hresultSFalse         uint32 = 0x00000001
	hresultRPCChangedMode uint32 = 0x80010106
)

var (
	modCombase                 = windows.NewLazySystemDLL("combase.dll")
	procRoInitialize           = modCombase.NewProc("RoInitialize")
	procRoUninitialize         = modCombase.NewProc("RoUninitialize")
	procRoActivateInstance     = modCombase.NewProc("RoActivateInstance")
	procRoGetActivationFactory = modCombase.NewProc("RoGetActivationFactory")
	procWindowsCreateString    = modCombase.NewProc("WindowsCreateString")
	procWindowsDeleteString    = modCombase.NewProc("WindowsDeleteString")
)

// HString is an opaque Windows Runtime HSTRING handle.
type HString uintptr

func hresultFailed(hr uintptr) bool {
	return int32(uint32(hr)) < 0
}

func hresultError(op string, hr uintptr) error {
	return fmt.Errorf("winrt: %s: %w", op, ole.NewError(uintptr(uint32(hr))))
}

// RoInitialize initializes the Windows Runtime on the current OS thread.
// Callers must lock the goroutine to an OS thread (runtime.LockOSThread) and
// invoke RoUninitialize on that same thread when shouldUninit is true.
func RoInitialize(initType uint32) (shouldUninit bool, err error) {
	if err := procRoInitialize.Find(); err != nil {
		return false, fmt.Errorf("winrt: combase.dll RoInitialize unavailable: %w", err)
	}
	hr, _, _ := procRoInitialize.Call(uintptr(initType))
	code := uint32(hr)
	switch code {
	case hresultSOK, hresultSFalse:
		return true, nil
	case hresultRPCChangedMode:
		// Thread was already initialized in a different apartment model;
		// agile WinRT notification classes still work, and we must not uninitialize.
		return false, nil
	default:
		return false, hresultError("RoInitialize", hr)
	}
}

// RoUninitialize uninitializes the Windows Runtime on the current OS thread.
func RoUninitialize() {
	if err := procRoUninitialize.Find(); err != nil {
		return
	}
	_, _, _ = procRoUninitialize.Call()
}

// NewHString creates a WinRT HSTRING from s using exact UTF-16 code unit length
// (safe for supplementary Unicode characters such as emojis).
func NewHString(s string) (HString, error) {
	if s == "" {
		return 0, nil
	}
	if err := procWindowsCreateString.Find(); err != nil {
		return 0, fmt.Errorf("winrt: WindowsCreateString unavailable: %w", err)
	}
	u16 := utf16.Encode([]rune(s))
	var h HString
	hr, _, _ := procWindowsCreateString.Call(
		uintptr(unsafe.Pointer(&u16[0])),
		uintptr(uint32(len(u16))),
		uintptr(unsafe.Pointer(&h)),
	)
	runtime.KeepAlive(u16)
	if hresultFailed(hr) {
		return 0, hresultError("WindowsCreateString", hr)
	}
	return h, nil
}

// DeleteHString frees an HSTRING handle. A zero handle is a safe no-op.
func DeleteHString(h HString) {
	if h == 0 {
		return
	}
	if err := procWindowsDeleteString.Find(); err != nil {
		return
	}
	_, _, _ = procWindowsDeleteString.Call(uintptr(h))
}

// RoActivateInstance activates a WinRT runtime class and returns its IInspectable.
func RoActivateInstance(classID string) (*ole.IInspectable, error) {
	if err := procRoActivateInstance.Find(); err != nil {
		return nil, fmt.Errorf("winrt: RoActivateInstance unavailable: %w", err)
	}
	hClass, err := NewHString(classID)
	if err != nil {
		return nil, err
	}
	defer DeleteHString(hClass)

	var ins *ole.IInspectable
	hr, _, _ := procRoActivateInstance.Call(
		uintptr(hClass),
		uintptr(unsafe.Pointer(&ins)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("RoActivateInstance("+classID+")", hr)
	}
	if ins == nil {
		return nil, fmt.Errorf("winrt: RoActivateInstance(%s): returned nil instance", classID)
	}
	return ins, nil
}

// RoGetActivationFactory retrieves the requested factory/statics interface for classID.
func RoGetActivationFactory(classID string, iid *ole.GUID) (*ole.IInspectable, error) {
	if err := procRoGetActivationFactory.Find(); err != nil {
		return nil, fmt.Errorf("winrt: RoGetActivationFactory unavailable: %w", err)
	}
	hClass, err := NewHString(classID)
	if err != nil {
		return nil, err
	}
	defer DeleteHString(hClass)

	var ins *ole.IInspectable
	hr, _, _ := procRoGetActivationFactory.Call(
		uintptr(hClass),
		uintptr(unsafe.Pointer(iid)),
		uintptr(unsafe.Pointer(&ins)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("RoGetActivationFactory("+classID+")", hr)
	}
	if ins == nil {
		return nil, fmt.Errorf("winrt: RoGetActivationFactory(%s): returned nil factory", classID)
	}
	return ins, nil
}

// queryInterface invokes IUnknown::QueryInterface without panicking.
func queryInterface[T any](unk *ole.IUnknown, iid *ole.GUID) (*T, error) {
	var out *T
	hr, _, _ := syscall.SyscallN(
		unk.VTable().QueryInterface,
		uintptr(unsafe.Pointer(unk)),
		uintptr(unsafe.Pointer(iid)),
		uintptr(unsafe.Pointer(&out)),
	)
	if hresultFailed(hr) {
		return nil, hresultError("QueryInterface("+iid.String()+")", hr)
	}
	if out == nil {
		return nil, fmt.Errorf("winrt: QueryInterface(%s): returned nil interface", iid.String())
	}
	return out, nil
}
