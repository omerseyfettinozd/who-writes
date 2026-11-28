//go:build windows

package desktop

import (
	"context"
	"fmt"
	"log/slog"
	"runtime"
	"sync"
	"sync/atomic"
	"syscall"
	"unsafe"

	"golang.org/x/sys/windows"
)

var (
	winKernel32            = windows.NewLazySystemDLL("kernel32.dll")
	procGetModuleHandleW   = winKernel32.NewProc("GetModuleHandleW")
	winShell32             = windows.NewLazySystemDLL("shell32.dll")
	procShellNotifyIconW   = winShell32.NewProc("Shell_NotifyIconW")
	winUser32              = windows.NewLazySystemDLL("user32.dll")
	procRegisterClassExW   = winUser32.NewProc("RegisterClassExW")
	procUnregisterClassW   = winUser32.NewProc("UnregisterClassW")
	procCreateWindowExW    = winUser32.NewProc("CreateWindowExW")
	procDestroyWindow      = winUser32.NewProc("DestroyWindow")
	procDefWindowProcW     = winUser32.NewProc("DefWindowProcW")
	procGetMessageW        = winUser32.NewProc("GetMessageW")
	procTranslateMessage   = winUser32.NewProc("TranslateMessage")
	procDispatchMessageW   = winUser32.NewProc("DispatchMessageW")
	procPostMessageW       = winUser32.NewProc("PostMessageW")
	procPostQuitMessage    = winUser32.NewProc("PostQuitMessage")
	procRegisterWindowMsgW = winUser32.NewProc("RegisterWindowMessageW")
	procCreatePopupMenu    = winUser32.NewProc("CreatePopupMenu")
	procDestroyMenu        = winUser32.NewProc("DestroyMenu")
	procInsertMenuItemW    = winUser32.NewProc("InsertMenuItemW")
	procSetMenuItemInfoW   = winUser32.NewProc("SetMenuItemInfoW")
	procTrackPopupMenu     = winUser32.NewProc("TrackPopupMenu")
	procGetCursorPos       = winUser32.NewProc("GetCursorPos")
	procSetForegroundWin   = winUser32.NewProc("SetForegroundWindow")
	procLoadImageW         = winUser32.NewProc("LoadImageW")
	procLoadIconW          = winUser32.NewProc("LoadIconW")
	procDestroyIcon        = winUser32.NewProc("DestroyIcon")
)

const (
	wmNull        = 0x0000
	wmDestroy     = 0x0002
	wmClose       = 0x0010
	wmEndSession  = 0x0016
	wmCommand     = 0x0111
	wmLButtonUp   = 0x0202
	wmRButtonUp   = 0x0205
	wmContextMenu = 0x007B
	wmUser        = 0x0400

	wmTrayCallback = wmUser + 1
	wmTrayUpdate   = wmUser + 2

	nimAdd    = 0x00000000
	nimModify = 0x00000001
	nimDelete = 0x00000002

	nifMessage = 0x00000001
	nifIcon    = 0x00000002
	nifTip     = 0x00000004

	miimState  = 0x00000001
	miimID     = 0x00000002
	miimFType  = 0x00000100
	miimString = 0x00000040

	mftString    = 0x00000000
	mftSeparator = 0x00000800

	mfsEnabled  = 0x00000000
	mfsDisabled = 0x00000003

	tpmLeftAlign   = 0x0000
	tpmBottomAlign = 0x0020

	imageIcon       = 1
	lrLoadFromFile  = 0x00000010
	lrDefaultSize   = 0x00000040
	idiApplication  = 32512
	cwUseDefault    = 0x80000000
	wsOverlappedWin = 0x00CF0000
)

type winWndClassEx struct {
	Size       uint32
	Style      uint32
	WndProc    uintptr
	ClsExtra   int32
	WndExtra   int32
	Instance   windows.Handle
	Icon       windows.Handle
	Cursor     windows.Handle
	Background windows.Handle
	MenuName   *uint16
	ClassName  *uint16
	IconSm     windows.Handle
}

type winNotifyIconData struct {
	Size            uint32
	Wnd             windows.Handle
	ID              uint32
	Flags           uint32
	CallbackMessage uint32
	Icon            windows.Handle
	Tip             [128]uint16
	State           uint32
	StateMask       uint32
	Info            [256]uint16
	TimeoutOrVer    uint32
	InfoTitle       [64]uint16
	InfoFlags       uint32
	GuidItem        windows.GUID
	BalloonIcon     windows.Handle
}

type winMenuItemInfo struct {
	Size      uint32
	Mask      uint32
	FType     uint32
	FState    uint32
	WID       uint32
	HSubMenu  windows.Handle
	HBMPCheck windows.Handle
	HBMPUnchk windows.Handle
	ItemData  uintptr
	TypeData  *uint16
	Cch       uint32
	HBMPItem  windows.Handle
}

type winPoint struct {
	X, Y int32
}

type winMsg struct {
	HWnd    windows.Handle
	Message uint32
	WParam  uintptr
	LParam  uintptr
	Time    uint32
	Pt      winPoint
}

var (
	winTraySeq      atomic.Uint64
	winTrayRegistry sync.Map // map[windows.Handle]*windowsTray
	winTrayCreating sync.Mutex
	winTrayActive   *windowsTray
	winWndProcOnce  sync.Once
	winWndProcPtr   uintptr
)

func getWinWndProc() uintptr {
	winWndProcOnce.Do(func() {
		winWndProcPtr = syscall.NewCallback(winTrayWndProc)
	})
	return winWndProcPtr
}

func winTrayWndProc(hwnd windows.Handle, msg uint32, wParam, lParam uintptr) uintptr {
	var t *windowsTray
	if v, ok := winTrayRegistry.Load(hwnd); ok {
		t = v.(*windowsTray)
	} else {
		t = winTrayActive
	}
	if t != nil {
		return t.handleMessage(hwnd, msg, wParam, lParam)
	}
	ret, _, _ := procDefWindowProcW.Call(uintptr(hwnd), uintptr(msg), wParam, lParam)
	return ret
}

type windowsTray struct {
	dataDir   string
	log       *slog.Logger
	callbacks TrayCallbacks

	mu               sync.Mutex
	state            TrayState
	hwnd             windows.Handle
	hInst            windows.Handle
	hMenu            windows.Handle
	hIcon            windows.Handle
	ownsIcon         bool
	className        *uint16
	wmTaskbarCreated uint32
	nid              winNotifyIconData
	nidAdded         bool
	closed           bool

	doneCh    chan struct{}
	closeOnce sync.Once
}

// NewTray creates a native Windows Shell_NotifyIconW + Win32 popup menu tray.
func NewTray(opts TrayOptions) Tray {
	log := opts.Log
	if log == nil {
		log = slog.Default()
	}
	return &windowsTray{
		dataDir:   opts.DataDir,
		log:       log,
		callbacks: opts.Callbacks,
		state:     opts.InitialState,
		doneCh:    make(chan struct{}),
	}
}

func (t *windowsTray) Start(ctx context.Context) error {
	initCh := make(chan error, 1)
	go t.runLoop(initCh)

	if err := <-initCh; err != nil {
		<-t.doneCh
		return err
	}

	go func() {
		select {
		case <-ctx.Done():
			_ = t.Close()
		case <-t.doneCh:
		}
	}()
	return nil
}

func (t *windowsTray) runLoop(initCh chan<- error) {
	defer close(t.doneCh)
	runtime.LockOSThread()
	defer runtime.UnlockOSThread()

	if err := t.initWindowAndIcon(); err != nil {
		initCh <- err
		return
	}
	initCh <- nil

	var m winMsg
	for {
		ret, _, _ := procGetMessageW.Call(uintptr(unsafe.Pointer(&m)), 0, 0, 0)
		if int32(ret) <= 0 {
			break
		}
		_, _, _ = procTranslateMessage.Call(uintptr(unsafe.Pointer(&m)))
		_, _, _ = procDispatchMessageW.Call(uintptr(unsafe.Pointer(&m)))
	}

	t.cleanupOnThread()
}

func (t *windowsTray) initWindowAndIcon() error {
	hInstRaw, _, err := procGetModuleHandleW.Call(0)
	if hInstRaw == 0 {
		return fmt.Errorf("%w: GetModuleHandleW: %v", ErrTrayUnavailable, err)
	}
	hInst := windows.Handle(hInstRaw)

	classStr := fmt.Sprintf("WhoWritesTrayClass_%d", winTraySeq.Add(1))
	classUTF16, err := windows.UTF16PtrFromString(classStr)
	if err != nil {
		return fmt.Errorf("desktop: utf16 class name: %w", err)
	}

	taskbarStr, _ := windows.UTF16PtrFromString("TaskbarCreated")
	wmTaskbar, _, _ := procRegisterWindowMsgW.Call(uintptr(unsafe.Pointer(taskbarStr)))

	hIcon, ownsIcon := t.loadIcon()

	wc := winWndClassEx{
		Size:      uint32(unsafe.Sizeof(winWndClassEx{})),
		WndProc:   getWinWndProc(),
		Instance:  hInst,
		Icon:      hIcon,
		IconSm:    hIcon,
		ClassName: classUTF16,
	}
	if ret, _, regErr := procRegisterClassExW.Call(uintptr(unsafe.Pointer(&wc))); ret == 0 {
		if ownsIcon && hIcon != 0 {
			_, _, _ = procDestroyIcon.Call(uintptr(hIcon))
		}
		return fmt.Errorf("%w: RegisterClassExW: %v", ErrTrayUnavailable, regErr)
	}

	winTitle, _ := windows.UTF16PtrFromString(TrayTitle)

	winTrayCreating.Lock()
	winTrayActive = t
	hwndRaw, _, createErr := procCreateWindowExW.Call(
		0,
		uintptr(unsafe.Pointer(classUTF16)),
		uintptr(unsafe.Pointer(winTitle)),
		wsOverlappedWin,
		cwUseDefault, cwUseDefault, cwUseDefault, cwUseDefault,
		0, 0, uintptr(hInst), 0,
	)
	winTrayActive = nil
	winTrayCreating.Unlock()

	if hwndRaw == 0 {
		_, _, _ = procUnregisterClassW.Call(uintptr(unsafe.Pointer(classUTF16)), uintptr(hInst))
		if ownsIcon && hIcon != 0 {
			_, _, _ = procDestroyIcon.Call(uintptr(hIcon))
		}
		return fmt.Errorf("%w: CreateWindowExW: %v", ErrTrayUnavailable, createErr)
	}

	hwnd := windows.Handle(hwndRaw)
	winTrayRegistry.Store(hwnd, t)

	hMenuRaw, _, menuErr := procCreatePopupMenu.Call()
	if hMenuRaw == 0 {
		winTrayRegistry.Delete(hwnd)
		_, _, _ = procDestroyWindow.Call(uintptr(hwnd))
		_, _, _ = procUnregisterClassW.Call(uintptr(unsafe.Pointer(classUTF16)), uintptr(hInst))
		if ownsIcon && hIcon != 0 {
			_, _, _ = procDestroyIcon.Call(uintptr(hIcon))
		}
		return fmt.Errorf("%w: CreatePopupMenu: %v", ErrTrayUnavailable, menuErr)
	}

	t.mu.Lock()
	t.hwnd = hwnd
	t.hInst = hInst
	t.hMenu = windows.Handle(hMenuRaw)
	t.hIcon = hIcon
	t.ownsIcon = ownsIcon
	t.className = classUTF16
	t.wmTaskbarCreated = uint32(wmTaskbar)
	st := t.state
	t.mu.Unlock()

	t.populateMenu(st)

	nid := winNotifyIconData{
		Size:            uint32(unsafe.Sizeof(winNotifyIconData{})),
		Wnd:             hwnd,
		ID:              1,
		Flags:           nifMessage | nifIcon | nifTip,
		CallbackMessage: wmTrayCallback,
		Icon:            hIcon,
	}
	copyUTF16Tip(&nid.Tip, TooltipText(st))

	if ret, _, addErr := procShellNotifyIconW.Call(nimAdd, uintptr(unsafe.Pointer(&nid))); ret == 0 {
		t.cleanupOnThread()
		return fmt.Errorf("%w: Shell_NotifyIconW(NIM_ADD): %v", ErrTrayUnavailable, addErr)
	}

	t.mu.Lock()
	t.nid = nid
	t.nidAdded = true
	t.mu.Unlock()
	return nil
}

func (t *windowsTray) loadIcon() (windows.Handle, bool) {
	if t.dataDir != "" {
		if icoPath, err := EnsureTrayICOFile(t.dataDir); err == nil {
			if p, uErr := windows.UTF16PtrFromString(icoPath); uErr == nil {
				h, _, _ := procLoadImageW.Call(0, uintptr(unsafe.Pointer(p)), imageIcon, 0, 0, lrLoadFromFile|lrDefaultSize)
				if h != 0 {
					return windows.Handle(h), true
				}
			}
		}
	}
	h, _, _ := procLoadIconW.Call(0, idiApplication)
	return windows.Handle(h), false
}

func (t *windowsTray) populateMenu(st TrayState) {
	t.insertMenuItem(0, menuIDOpen, LabelOpenUI, false, true)
	t.insertMenuItem(1, menuIDSep1, "", true, false)
	t.insertMenuItem(2, menuIDPause, PauseLabel(st.Paused), false, true)
	t.insertMenuItem(3, menuIDStatus, StatusLabel(st.Conn), false, false)
	t.insertMenuItem(4, menuIDSep2, "", true, false)
	t.insertMenuItem(5, menuIDQuit, LabelQuit, false, true)
}

func (t *windowsTray) insertMenuItem(pos uint32, id uint32, title string, separator, enabled bool) {
	mii := winMenuItemInfo{
		Size: uint32(unsafe.Sizeof(winMenuItemInfo{})),
		WID:  id,
	}
	if separator {
		mii.Mask = miimID | miimFType
		mii.FType = mftSeparator
	} else {
		pTitle, _ := windows.UTF16PtrFromString(title)
		mii.Mask = miimID | miimFType | miimState | miimString
		mii.FType = mftString
		if enabled {
			mii.FState = mfsEnabled
		} else {
			mii.FState = mfsDisabled
		}
		mii.TypeData = pTitle
	}
	_, _, _ = procInsertMenuItemW.Call(uintptr(t.hMenu), uintptr(pos), 1, uintptr(unsafe.Pointer(&mii)))
}

func (t *windowsTray) updateMenuItem(id uint32, title string, enabled bool) {
	pTitle, _ := windows.UTF16PtrFromString(title)
	mii := winMenuItemInfo{
		Size:     uint32(unsafe.Sizeof(winMenuItemInfo{})),
		Mask:     miimState | miimString,
		TypeData: pTitle,
	}
	if enabled {
		mii.FState = mfsEnabled
	} else {
		mii.FState = mfsDisabled
	}
	_, _, _ = procSetMenuItemInfoW.Call(uintptr(t.hMenu), uintptr(id), 0, uintptr(unsafe.Pointer(&mii)))
}

func (t *windowsTray) handleMessage(hwnd windows.Handle, msg uint32, wParam, lParam uintptr) uintptr {
	switch msg {
	case wmTrayCallback:
		switch uint32(lParam) {
		case wmLButtonUp:
			if t.callbacks.OnOpenUI != nil {
				go t.callbacks.OnOpenUI()
			}
		case wmRButtonUp, wmContextMenu:
			t.showContextMenu(hwnd)
		}
		return 0

	case wmTrayUpdate:
		t.applyStateOnThread()
		return 0

	case wmCommand:
		switch uint32(wParam & 0xFFFF) {
		case menuIDOpen:
			if t.callbacks.OnOpenUI != nil {
				go t.callbacks.OnOpenUI()
			}
		case menuIDPause:
			if t.callbacks.OnTogglePause != nil {
				go t.callbacks.OnTogglePause()
			}
		case menuIDQuit:
			if t.callbacks.OnQuit != nil {
				go t.callbacks.OnQuit()
			}
		}
		return 0

	case wmClose:
		_, _, _ = procDestroyWindow.Call(uintptr(hwnd))
		return 0

	case wmDestroy:
		t.deleteNotifyIconOnThread()
		_, _, _ = procPostQuitMessage.Call(0)
		return 0

	case wmEndSession:
		t.deleteNotifyIconOnThread()
		return 0
	}

	if t.wmTaskbarCreated != 0 && msg == t.wmTaskbarCreated {
		t.mu.Lock()
		nid := t.nid
		t.mu.Unlock()
		if ret, _, _ := procShellNotifyIconW.Call(nimAdd, uintptr(unsafe.Pointer(&nid))); ret != 0 {
			t.mu.Lock()
			t.nidAdded = true
			t.mu.Unlock()
		}
		return 0
	}

	ret, _, _ := procDefWindowProcW.Call(uintptr(hwnd), uintptr(msg), wParam, lParam)
	return ret
}

func (t *windowsTray) showContextMenu(hwnd windows.Handle) {
	var pt winPoint
	_, _, _ = procGetCursorPos.Call(uintptr(unsafe.Pointer(&pt)))
	_, _, _ = procSetForegroundWin.Call(uintptr(hwnd))
	_, _, _ = procTrackPopupMenu.Call(
		uintptr(t.hMenu),
		tpmBottomAlign|tpmLeftAlign,
		uintptr(pt.X),
		uintptr(pt.Y),
		0,
		uintptr(hwnd),
		0,
	)
	_, _, _ = procPostMessageW.Call(uintptr(hwnd), wmNull, 0, 0)
}

func (t *windowsTray) applyStateOnThread() {
	t.mu.Lock()
	st := t.state
	nid := t.nid
	added := t.nidAdded
	t.mu.Unlock()

	if t.hMenu != 0 {
		t.updateMenuItem(menuIDPause, PauseLabel(st.Paused), true)
		t.updateMenuItem(menuIDStatus, StatusLabel(st.Conn), false)
	}
	if added {
		copyUTF16Tip(&nid.Tip, TooltipText(st))
		nid.Flags = nifTip
		_, _, _ = procShellNotifyIconW.Call(nimModify, uintptr(unsafe.Pointer(&nid)))
		t.mu.Lock()
		t.nid.Tip = nid.Tip
		t.mu.Unlock()
	}
}

func (t *windowsTray) deleteNotifyIconOnThread() {
	t.mu.Lock()
	added := t.nidAdded
	nid := t.nid
	t.nidAdded = false
	t.mu.Unlock()
	if added {
		_, _, _ = procShellNotifyIconW.Call(nimDelete, uintptr(unsafe.Pointer(&nid)))
	}
}

func (t *windowsTray) cleanupOnThread() {
	t.deleteNotifyIconOnThread()

	t.mu.Lock()
	hwnd := t.hwnd
	hMenu := t.hMenu
	hIcon := t.hIcon
	ownsIcon := t.ownsIcon
	className := t.className
	hInst := t.hInst
	t.hwnd = 0
	t.hMenu = 0
	t.hIcon = 0
	t.ownsIcon = false
	t.className = nil
	t.mu.Unlock()

	if hwnd != 0 {
		winTrayRegistry.Delete(hwnd)
	}
	if hMenu != 0 {
		_, _, _ = procDestroyMenu.Call(uintptr(hMenu))
	}
	if ownsIcon && hIcon != 0 {
		_, _, _ = procDestroyIcon.Call(uintptr(hIcon))
	}
	if className != nil && hInst != 0 {
		_, _, _ = procUnregisterClassW.Call(uintptr(unsafe.Pointer(className)), uintptr(hInst))
	}
}

// Update schedules a thread-safe tray menu and tooltip refresh.
func (t *windowsTray) Update(state TrayState) {
	t.mu.Lock()
	if t.closed {
		t.mu.Unlock()
		return
	}
	t.state = state
	hwnd := t.hwnd
	t.mu.Unlock()

	if hwnd != 0 {
		_, _, _ = procPostMessageW.Call(uintptr(hwnd), wmTrayUpdate, 0, 0)
	}
}

// Close tears down the tray icon and stops the Win32 message loop.
func (t *windowsTray) Close() error {
	t.closeOnce.Do(func() {
		t.mu.Lock()
		t.closed = true
		hwnd := t.hwnd
		t.mu.Unlock()

		if hwnd != 0 {
			_, _, _ = procPostMessageW.Call(uintptr(hwnd), wmClose, 0, 0)
			<-t.doneCh
		}
	})
	return nil
}

func copyUTF16Tip(dst *[128]uint16, s string) {
	for i := range dst {
		dst[i] = 0
	}
	u16, err := windows.UTF16FromString(s)
	if err != nil {
		return
	}
	if len(u16) > len(dst) {
		u16 = u16[:len(dst)]
		u16[len(dst)-1] = 0
	}
	copy(dst[:], u16)
}
