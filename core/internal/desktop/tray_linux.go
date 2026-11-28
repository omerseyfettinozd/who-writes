//go:build linux && !android

package desktop

import (
	"bytes"
	"context"
	"fmt"
	"image"
	_ "image/png"
	"log/slog"
	"os"
	"sync"
	"sync/atomic"

	"github.com/godbus/dbus/v5"
	"github.com/godbus/dbus/v5/introspect"
	"github.com/godbus/dbus/v5/prop"
	"github.com/omerseyfettinozd/who-writes/core/internal/desktop/assets"
)

const (
	sniObjectPath   = dbus.ObjectPath("/StatusNotifierItem")
	sniMenuPath     = dbus.ObjectPath("/StatusNotifierItem/menu")
	sniInterface    = "org.kde.StatusNotifierItem"
	sniWatcherName  = "org.kde.StatusNotifierWatcher"
	sniWatcherPath  = dbus.ObjectPath("/StatusNotifierWatcher")
	dbusMenuIface   = "com.canonical.dbusmenu"
	dbusServiceName = "org.freedesktop.DBus"
	dbusObjectPath  = dbus.ObjectPath("/org/freedesktop/DBus")
)

var linuxTraySeq atomic.Uint64

// sniPixmap matches the org.kde.StatusNotifierItem IconPixmap element (iiay).
type sniPixmap struct {
	Width  int32
	Height int32
	Data   []byte
}

// sniTooltip matches the org.kde.StatusNotifierItem ToolTip property (sa(iiay)ss).
type sniTooltip struct {
	IconName    string
	IconPixmaps []sniPixmap
	Title       string
	Description string
}

// dbusMenuLayout matches com.canonical.dbusmenu layout node (ia{sv}av).
type dbusMenuLayout struct {
	ID       int32
	Props    map[string]dbus.Variant
	Children []dbus.Variant
}

// dbusMenuPropEntry matches com.canonical.dbusmenu (ia{sv}).
type dbusMenuPropEntry struct {
	ID    int32
	Props map[string]dbus.Variant
}

// dbusMenuEventEntry matches com.canonical.dbusmenu EventGroup input (isvu).
type dbusMenuEventEntry struct {
	ID        int32
	EventID   string
	Data      dbus.Variant
	Timestamp uint32
}

type linuxTray struct {
	log       *slog.Logger
	callbacks TrayCallbacks
	pixmaps   []sniPixmap

	mu          sync.RWMutex
	state       TrayState
	menuVersion uint32
	conn        *dbus.Conn
	sniProps    *prop.Properties
	menuProps   *prop.Properties
	busName     string
	closed      bool

	stopCh    chan struct{}
	closeOnce sync.Once
	wg        sync.WaitGroup
}

// NewTray creates a native Linux StatusNotifierItem + DBusMenu tray.
func NewTray(opts TrayOptions) Tray {
	log := opts.Log
	if log == nil {
		log = slog.Default()
	}
	return &linuxTray{
		log:         log,
		callbacks:   opts.Callbacks,
		pixmaps:     buildSNIPixmaps(assets.Icon32PNG, assets.Icon16PNG),
		state:       opts.InitialState,
		menuVersion: 1,
		stopCh:      make(chan struct{}),
	}
}

// Start exports the SNI item and DBusMenu on a dedicated session D-Bus
// connection and registers with org.kde.StatusNotifierWatcher. Returns
// ErrTrayUnavailable if no session bus or SNI watcher is available.
func (t *linuxTray) Start(ctx context.Context) error {
	conn, err := dbus.ConnectSessionBus()
	if err != nil {
		return fmt.Errorf("%w: connect session bus: %v", ErrTrayUnavailable, err)
	}

	var hasWatcher bool
	watcherCheck := conn.Object(dbusServiceName, dbusObjectPath).Call(
		dbusServiceName+".NameHasOwner", 0, sniWatcherName,
	)
	if watcherCheck.Err != nil {
		_ = conn.Close()
		return fmt.Errorf("%w: query StatusNotifierWatcher: %v", ErrTrayUnavailable, watcherCheck.Err)
	}
	if err := watcherCheck.Store(&hasWatcher); err != nil || !hasWatcher {
		_ = conn.Close()
		return fmt.Errorf("%w: %s is not running", ErrTrayUnavailable, sniWatcherName)
	}

	seq := linuxTraySeq.Add(1)
	busName := fmt.Sprintf("org.kde.StatusNotifierItem-%d-%d", os.Getpid(), seq)
	if _, err := conn.RequestName(busName, dbus.NameFlagDoNotQueue); err != nil {
		t.log.Debug("request SNI well-known name failed; continuing with unique bus name", "name", busName, "error", err)
		busName = conn.Names()[0]
	}

	sniObj := &sniHandler{tray: t}
	menuObj := &dbusMenuHandler{tray: t}

	if err := conn.Export(sniObj, sniObjectPath, sniInterface); err != nil {
		_ = conn.Close()
		return fmt.Errorf("desktop: export SNI item: %w", err)
	}
	if err := conn.Export(menuObj, sniMenuPath, dbusMenuIface); err != nil {
		_ = conn.Close()
		return fmt.Errorf("desktop: export dbusmenu: %w", err)
	}

	sniProps, err := prop.Export(conn, sniObjectPath, t.sniPropSpec())
	if err != nil {
		_ = conn.Close()
		return fmt.Errorf("desktop: export SNI properties: %w", err)
	}
	menuProps, err := prop.Export(conn, sniMenuPath, t.menuPropSpec())
	if err != nil {
		_ = conn.Close()
		return fmt.Errorf("desktop: export dbusmenu properties: %w", err)
	}

	if err := exportSNIIntrospection(conn); err != nil {
		_ = conn.Close()
		return fmt.Errorf("desktop: export SNI introspection: %w", err)
	}

	regTarget := string(sniObjectPath)
	if err := conn.Object(sniWatcherName, sniWatcherPath).Call(
		sniWatcherName+".RegisterStatusNotifierItem", 0, regTarget,
	).Err; err != nil {
		_ = conn.Close()
		return fmt.Errorf("%w: register with StatusNotifierWatcher: %v", ErrTrayUnavailable, err)
	}

	t.mu.Lock()
	t.conn = conn
	t.sniProps = sniProps
	t.menuProps = menuProps
	t.busName = busName
	t.mu.Unlock()

	t.wg.Add(1)
	go t.watchSNIWatcher(ctx, conn, regTarget)

	return nil
}

func (t *linuxTray) watchSNIWatcher(ctx context.Context, conn *dbus.Conn, regTarget string) {
	defer t.wg.Done()

	if err := conn.AddMatchSignal(
		dbus.WithMatchObjectPath(dbusObjectPath),
		dbus.WithMatchInterface(dbusServiceName),
		dbus.WithMatchSender(dbusServiceName),
		dbus.WithMatchMember("NameOwnerChanged"),
		dbus.WithMatchArg(0, sniWatcherName),
	); err != nil {
		t.log.Debug("failed to subscribe to StatusNotifierWatcher NameOwnerChanged", "error", err)
		return
	}

	sigCh := make(chan *dbus.Signal, 8)
	conn.Signal(sigCh)
	defer conn.RemoveSignal(sigCh)

	for {
		select {
		case <-ctx.Done():
			return
		case <-t.stopCh:
			return
		case sig, ok := <-sigCh:
			if !ok || sig == nil || len(sig.Body) < 3 {
				return
			}
			if newOwner, ok := sig.Body[2].(string); ok && newOwner != "" {
				call := conn.Object(sniWatcherName, sniWatcherPath).Call(
					sniWatcherName+".RegisterStatusNotifierItem", 0, regTarget,
				)
				if call.Err != nil {
					t.log.Debug("failed to re-register SNI item after watcher restart", "error", call.Err)
				}
			}
		}
	}
}

// Update refreshes the tray's pause and status items and emits DBusMenu update signals.
func (t *linuxTray) Update(state TrayState) {
	t.mu.Lock()
	if t.closed {
		t.mu.Unlock()
		return
	}
	t.state = state
	t.menuVersion++
	rev := t.menuVersion
	conn := t.conn
	sniProps := t.sniProps
	menuProps := t.menuProps
	t.mu.Unlock()

	if conn == nil {
		return
	}

	if sniProps != nil {
		_ = sniProps.Set(sniInterface, "ToolTip", dbus.MakeVariant(sniTooltip{
			Title:       TrayTitle,
			Description: TooltipText(state),
		}))
		_ = conn.Emit(sniObjectPath, sniInterface+".NewToolTip")
	}

	if menuProps != nil {
		_ = menuProps.Set(dbusMenuIface, "Version", dbus.MakeVariant(rev))
	}

	updated := []dbusMenuPropEntry{
		{
			ID: menuIDPause,
			Props: map[string]dbus.Variant{
				"label":   dbus.MakeVariant(PauseLabel(state.Paused)),
				"enabled": dbus.MakeVariant(true),
			},
		},
		{
			ID: menuIDStatus,
			Props: map[string]dbus.Variant{
				"label":   dbus.MakeVariant(StatusLabel(state.Conn)),
				"enabled": dbus.MakeVariant(false),
			},
		},
	}
	removed := []struct {
		ID    int32
		Props []string
	}{}
	_ = conn.Emit(sniMenuPath, dbusMenuIface+".ItemsPropertiesUpdated", updated, removed)
	_ = conn.Emit(sniMenuPath, dbusMenuIface+".LayoutUpdated", rev, int32(0))
}

// Close unregisters and closes the dedicated D-Bus connection.
func (t *linuxTray) Close() error {
	var closeErr error
	t.closeOnce.Do(func() {
		t.mu.Lock()
		t.closed = true
		conn := t.conn
		t.conn = nil
		t.mu.Unlock()

		close(t.stopCh)
		if conn != nil {
			closeErr = conn.Close()
		}
		t.wg.Wait()
	})
	if closeErr != nil {
		return fmt.Errorf("desktop: close linux tray dbus connection: %w", closeErr)
	}
	return nil
}

func (t *linuxTray) sniPropSpec() map[string]map[string]*prop.Prop {
	t.mu.RLock()
	st := t.state
	t.mu.RUnlock()

	return map[string]map[string]*prop.Prop{
		sniInterface: {
			"Category":   {Value: "ApplicationStatus", Emit: prop.EmitTrue},
			"Id":         {Value: "who-writes", Emit: prop.EmitTrue},
			"Title":      {Value: TrayTitle, Emit: prop.EmitTrue},
			"Status":     {Value: "Active", Emit: prop.EmitTrue},
			"WindowId":   {Value: int32(0), Emit: prop.EmitTrue},
			"IconName":   {Value: "", Emit: prop.EmitTrue},
			"IconPixmap": {Value: t.pixmaps, Emit: prop.EmitTrue},
			"Menu":       {Value: sniMenuPath, Emit: prop.EmitTrue},
			"ItemIsMenu": {Value: false, Emit: prop.EmitTrue},
			"ToolTip": {
				Value: sniTooltip{
					Title:       TrayTitle,
					Description: TooltipText(st),
				},
				Writable: true,
				Emit:     prop.EmitTrue,
			},
		},
	}
}

func (t *linuxTray) menuPropSpec() map[string]map[string]*prop.Prop {
	t.mu.RLock()
	rev := t.menuVersion
	t.mu.RUnlock()

	return map[string]map[string]*prop.Prop{
		dbusMenuIface: {
			"Version":       {Value: rev, Writable: true, Emit: prop.EmitTrue},
			"TextDirection": {Value: "ltr", Emit: prop.EmitTrue},
			"Status":        {Value: "normal", Emit: prop.EmitTrue},
			"IconThemePath": {Value: []string{}, Emit: prop.EmitTrue},
		},
	}
}

func (t *linuxTray) buildRootLayout() (uint32, dbusMenuLayout) {
	t.mu.RLock()
	rev := t.menuVersion
	st := t.state
	t.mu.RUnlock()

	children := []dbus.Variant{
		dbus.MakeVariant(menuItemLayout(menuIDOpen, LabelOpenUI, true)),
		dbus.MakeVariant(menuSeparatorLayout(menuIDSep1)),
		dbus.MakeVariant(menuItemLayout(menuIDPause, PauseLabel(st.Paused), true)),
		dbus.MakeVariant(menuItemLayout(menuIDStatus, StatusLabel(st.Conn), false)),
		dbus.MakeVariant(menuSeparatorLayout(menuIDSep2)),
		dbus.MakeVariant(menuItemLayout(menuIDQuit, LabelQuit, true)),
	}
	root := dbusMenuLayout{
		ID: 0,
		Props: map[string]dbus.Variant{
			"children-display": dbus.MakeVariant("submenu"),
		},
		Children: children,
	}
	return rev, root
}

func (t *linuxTray) itemProps(id int32) (map[string]dbus.Variant, bool) {
	t.mu.RLock()
	st := t.state
	t.mu.RUnlock()

	switch id {
	case 0:
		return map[string]dbus.Variant{"children-display": dbus.MakeVariant("submenu")}, true
	case menuIDOpen:
		return menuItemLayout(menuIDOpen, LabelOpenUI, true).Props, true
	case menuIDSep1:
		return menuSeparatorLayout(menuIDSep1).Props, true
	case menuIDPause:
		return menuItemLayout(menuIDPause, PauseLabel(st.Paused), true).Props, true
	case menuIDStatus:
		return menuItemLayout(menuIDStatus, StatusLabel(st.Conn), false).Props, true
	case menuIDSep2:
		return menuSeparatorLayout(menuIDSep2).Props, true
	case menuIDQuit:
		return menuItemLayout(menuIDQuit, LabelQuit, true).Props, true
	default:
		return nil, false
	}
}

func (t *linuxTray) dispatchClick(id int32) {
	switch id {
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
}

func menuItemLayout(id int32, label string, enabled bool) dbusMenuLayout {
	return dbusMenuLayout{
		ID: id,
		Props: map[string]dbus.Variant{
			"label":   dbus.MakeVariant(label),
			"enabled": dbus.MakeVariant(enabled),
			"visible": dbus.MakeVariant(true),
		},
		Children: []dbus.Variant{},
	}
}

func menuSeparatorLayout(id int32) dbusMenuLayout {
	return dbusMenuLayout{
		ID: id,
		Props: map[string]dbus.Variant{
			"type":    dbus.MakeVariant("separator"),
			"visible": dbus.MakeVariant(true),
		},
		Children: []dbus.Variant{},
	}
}

// sniHandler implements org.kde.StatusNotifierItem methods.
type sniHandler struct {
	tray *linuxTray
}

func (h *sniHandler) Activate(_, _ int32) *dbus.Error {
	h.tray.dispatchClick(menuIDOpen)
	return nil
}

func (h *sniHandler) SecondaryActivate(_, _ int32) *dbus.Error { return nil }
func (h *sniHandler) ContextMenu(_, _ int32) *dbus.Error       { return nil }
func (h *sniHandler) Scroll(_ int32, _ string) *dbus.Error     { return nil }

// dbusMenuHandler implements com.canonical.dbusmenu methods.
type dbusMenuHandler struct {
	tray *linuxTray
}

func (h *dbusMenuHandler) GetLayout(parentID int32, recursionDepth int32, _ []string) (uint32, dbusMenuLayout, *dbus.Error) {
	rev, root := h.tray.buildRootLayout()
	if parentID == 0 {
		if recursionDepth == 0 {
			root.Children = []dbus.Variant{}
		}
		return rev, root, nil
	}
	if props, ok := h.tray.itemProps(parentID); ok {
		return rev, dbusMenuLayout{ID: parentID, Props: props, Children: []dbus.Variant{}}, nil
	}
	return rev, dbusMenuLayout{ID: parentID, Props: map[string]dbus.Variant{}, Children: []dbus.Variant{}}, nil
}

func (h *dbusMenuHandler) GetGroupProperties(ids []int32, _ []string) ([]dbusMenuPropEntry, *dbus.Error) {
	out := make([]dbusMenuPropEntry, 0, len(ids))
	for _, id := range ids {
		if props, ok := h.tray.itemProps(id); ok {
			out = append(out, dbusMenuPropEntry{ID: id, Props: props})
		}
	}
	return out, nil
}

func (h *dbusMenuHandler) GetProperty(id int32, name string) (dbus.Variant, *dbus.Error) {
	if props, ok := h.tray.itemProps(id); ok {
		if v, exists := props[name]; exists {
			return v, nil
		}
	}
	return dbus.Variant{}, nil
}

func (h *dbusMenuHandler) Event(id int32, eventID string, _ dbus.Variant, _ uint32) *dbus.Error {
	if eventID == "clicked" {
		h.tray.dispatchClick(id)
	}
	return nil
}

func (h *dbusMenuHandler) EventGroup(events []dbusMenuEventEntry) ([]int32, *dbus.Error) {
	for _, ev := range events {
		if ev.EventID == "clicked" {
			h.tray.dispatchClick(ev.ID)
		}
	}
	return []int32{}, nil
}

func (h *dbusMenuHandler) AboutToShow(_ int32) (bool, *dbus.Error) {
	return false, nil
}

func (h *dbusMenuHandler) AboutToShowGroup(_ []int32) ([]int32, []int32, *dbus.Error) {
	return []int32{}, []int32{}, nil
}

func buildSNIPixmaps(pngList ...[]byte) []sniPixmap {
	out := make([]sniPixmap, 0, len(pngList))
	for _, raw := range pngList {
		if px, ok := pngToSNIPixmap(raw); ok {
			out = append(out, px)
		}
	}
	return out
}

func pngToSNIPixmap(raw []byte) (sniPixmap, bool) {
	if len(raw) == 0 {
		return sniPixmap{}, false
	}
	img, _, err := image.Decode(bytes.NewReader(raw))
	if err != nil {
		return sniPixmap{}, false
	}
	b := img.Bounds()
	w, h := b.Dx(), b.Dy()
	data := make([]byte, w*h*4)
	off := 0
	for y := b.Min.Y; y < b.Max.Y; y++ {
		for x := b.Min.X; x < b.Max.X; x++ {
			r, g, bl, a := img.At(x, y).RGBA()
			data[off] = byte(a >> 8)
			data[off+1] = byte(r >> 8)
			data[off+2] = byte(g >> 8)
			data[off+3] = byte(bl >> 8)
			off += 4
		}
	}
	return sniPixmap{Width: int32(w), Height: int32(h), Data: data}, true
}

func exportSNIIntrospection(conn *dbus.Conn) error {
	sniNode := &introspect.Node{
		Name: string(sniObjectPath),
		Interfaces: []introspect.Interface{
			introspect.IntrospectData,
			prop.IntrospectData,
			{
				Name: sniInterface,
				Methods: []introspect.Method{
					{Name: "Activate", Args: []introspect.Arg{{Name: "x", Type: "i", Direction: "in"}, {Name: "y", Type: "i", Direction: "in"}}},
					{Name: "SecondaryActivate", Args: []introspect.Arg{{Name: "x", Type: "i", Direction: "in"}, {Name: "y", Type: "i", Direction: "in"}}},
					{Name: "ContextMenu", Args: []introspect.Arg{{Name: "x", Type: "i", Direction: "in"}, {Name: "y", Type: "i", Direction: "in"}}},
					{Name: "Scroll", Args: []introspect.Arg{{Name: "delta", Type: "i", Direction: "in"}, {Name: "orientation", Type: "s", Direction: "in"}}},
				},
				Properties: []introspect.Property{
					{Name: "Category", Type: "s", Access: "read"},
					{Name: "Id", Type: "s", Access: "read"},
					{Name: "Title", Type: "s", Access: "read"},
					{Name: "Status", Type: "s", Access: "read"},
					{Name: "WindowId", Type: "i", Access: "read"},
					{Name: "IconName", Type: "s", Access: "read"},
					{Name: "IconPixmap", Type: "a(iiay)", Access: "read"},
					{Name: "Menu", Type: "o", Access: "read"},
					{Name: "ItemIsMenu", Type: "b", Access: "read"},
					{Name: "ToolTip", Type: "(sa(iiay)ss)", Access: "read"},
				},
				Signals: []introspect.Signal{
					{Name: "NewTitle"},
					{Name: "NewIcon"},
					{Name: "NewToolTip"},
					{Name: "NewStatus", Args: []introspect.Arg{{Name: "status", Type: "s"}}},
				},
			},
		},
	}
	if err := conn.Export(introspect.NewIntrospectable(sniNode), sniObjectPath, "org.freedesktop.DBus.Introspectable"); err != nil {
		return err
	}

	menuNode := &introspect.Node{
		Name: string(sniMenuPath),
		Interfaces: []introspect.Interface{
			introspect.IntrospectData,
			prop.IntrospectData,
			{
				Name: dbusMenuIface,
				Methods: []introspect.Method{
					{
						Name: "GetLayout",
						Args: []introspect.Arg{
							{Name: "parentId", Type: "i", Direction: "in"},
							{Name: "recursionDepth", Type: "i", Direction: "in"},
							{Name: "propertyNames", Type: "as", Direction: "in"},
							{Name: "revision", Type: "u", Direction: "out"},
							{Name: "layout", Type: "(ia{sv}av)", Direction: "out"},
						},
					},
					{
						Name: "GetGroupProperties",
						Args: []introspect.Arg{
							{Name: "ids", Type: "ai", Direction: "in"},
							{Name: "propertyNames", Type: "as", Direction: "in"},
							{Name: "properties", Type: "a(ia{sv})", Direction: "out"},
						},
					},
					{
						Name: "GetProperty",
						Args: []introspect.Arg{
							{Name: "id", Type: "i", Direction: "in"},
							{Name: "name", Type: "s", Direction: "in"},
							{Name: "value", Type: "v", Direction: "out"},
						},
					},
					{
						Name: "Event",
						Args: []introspect.Arg{
							{Name: "id", Type: "i", Direction: "in"},
							{Name: "eventId", Type: "s", Direction: "in"},
							{Name: "data", Type: "v", Direction: "in"},
							{Name: "timestamp", Type: "u", Direction: "in"},
						},
					},
					{
						Name: "EventGroup",
						Args: []introspect.Arg{
							{Name: "events", Type: "a(isvu)", Direction: "in"},
							{Name: "idErrors", Type: "ai", Direction: "out"},
						},
					},
					{
						Name: "AboutToShow",
						Args: []introspect.Arg{
							{Name: "id", Type: "i", Direction: "in"},
							{Name: "needUpdate", Type: "b", Direction: "out"},
						},
					},
					{
						Name: "AboutToShowGroup",
						Args: []introspect.Arg{
							{Name: "ids", Type: "ai", Direction: "in"},
							{Name: "updatesNeeded", Type: "ai", Direction: "out"},
							{Name: "idErrors", Type: "ai", Direction: "out"},
						},
					},
				},
				Properties: []introspect.Property{
					{Name: "Version", Type: "u", Access: "read"},
					{Name: "TextDirection", Type: "s", Access: "read"},
					{Name: "Status", Type: "s", Access: "read"},
					{Name: "IconThemePath", Type: "as", Access: "read"},
				},
				Signals: []introspect.Signal{
					{
						Name: "ItemsPropertiesUpdated",
						Args: []introspect.Arg{
							{Name: "updatedProps", Type: "a(ia{sv})"},
							{Name: "removedProps", Type: "a(ias)"},
						},
					},
					{
						Name: "LayoutUpdated",
						Args: []introspect.Arg{
							{Name: "revision", Type: "u"},
							{Name: "parent", Type: "i"},
						},
					},
				},
			},
		},
	}
	return conn.Export(introspect.NewIntrospectable(menuNode), sniMenuPath, "org.freedesktop.DBus.Introspectable")
}
