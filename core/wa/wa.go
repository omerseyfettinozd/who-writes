// Package wa adapts go.mau.fi/whatsmeow into normalized Who Writes signals,
// connection lifecycle status, pairing flows, and contact/group queries.
package wa

import (
	"context"
	"database/sql"
	"errors"
	"fmt"
	"log/slog"
	"os"
	"path/filepath"
	"slices"
	"strings"
	"sync"
	"time"

	"go.mau.fi/whatsmeow"
	"go.mau.fi/whatsmeow/store"
	"go.mau.fi/whatsmeow/types"
	"go.mau.fi/whatsmeow/types/events"
	waLog "go.mau.fi/whatsmeow/util/log"
	"modernc.org/sqlite"

	"github.com/omerseyfettinozd/who-writes/core/model"
)

const (
	defaultDeviceName       = "Who Writes"
	defaultPresenceInterval = 10 * time.Minute
	defaultHealthInterval   = 30 * time.Second
	defaultContactsDebounce = 500 * time.Millisecond
	disconnectWarnAfter     = 2 * time.Minute
	keepAliveResetThreshold = 3
)

// LIDCache persists LID <-> PN mappings in the application store.
type LIDCache interface {
	PutLIDMapping(ctx context.Context, lid, pn string) error
	ResolveLID(ctx context.Context, lid string) (string, bool, error)
}

// Handlers receives normalized events from Client. Nil callbacks are ignored.
type Handlers struct {
	OnTyping          func(model.TypingSignal)
	OnMessage         func(model.MessageSignal)
	OnStatus          func(model.Status)
	OnQR              func(code string)
	OnPairCode        func(code string)
	OnPairSuccess     func(me model.Me)
	OnContactsChanged func()
	OnDisconnected    func()
	// OnPushName reports a meaningful WhatsApp push name for a canonical JID
	// (PN preferred, LID otherwise); called only when the name changed.
	OnPushName func(jid, pushName string)
}

// Config configures a WhatsApp Client.
type Config struct {
	DataDir    string
	Platform   string
	Version    string
	Log        *slog.Logger
	LIDs       LIDCache
	Handlers   Handlers
	DeviceName string // defaults to "Who Writes"
}

// Client wraps a whatsmeow.Client and its SQLite session container.
type Client struct {
	cfg       Config
	log       *slog.Logger
	waLogger  waLog.Logger
	container deviceContainer

	mu             sync.Mutex
	wa             *whatsmeow.Client
	status         model.Status
	started        bool
	closed         bool
	runCtx         context.Context
	runCancel      context.CancelFunc
	pairSeq        uint64
	pairCancel     context.CancelFunc
	qrActive       bool
	disconnectedAt time.Time
	warnedLongDisc bool

	lids   LIDCache // memoizing wrapper around cfg.LIDs (nil when unset)
	groups groupsCache

	pushMu    sync.Mutex
	pushNames map[string]string // jid -> last reported push name

	removeHandlers func(old *whatsmeow.Client)

	now              func() time.Time
	presenceInterval time.Duration
	healthInterval   time.Duration
	contactsDebounce *debouncer
	wg               sync.WaitGroup
}

var (
	registerDriverOnce sync.Once
	devicePropsMu      sync.Mutex
)

// ensureSQLite3Driver registers modernc.org/sqlite under the "sqlite3" name
// expected by whatsmeow's sqlstore, without panicking if another package
// (such as core/store) already registered it.
func ensureSQLite3Driver() {
	registerDriverOnce.Do(func() {
		if slices.Contains(sql.Drivers(), "sqlite3") {
			return
		}
		defer func() {
			// Guard against a concurrent registration from another package.
			_ = recover()
		}()
		sql.Register("sqlite3", &sqlite.Driver{})
	})
}

func buildSQLiteDSN(dbPath string) string {
	return fmt.Sprintf(
		"file:%s?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)&_pragma=temp_store(2)",
		filepath.ToSlash(dbPath),
	)
}

func configureDeviceProps(deviceName, version string) {
	if deviceName == "" {
		deviceName = defaultDeviceName
	}
	ver := [3]uint32{2, 0, 0}
	if parsed, err := store.ParseVersion(strings.TrimPrefix(version, "v")); err == nil && !parsed.IsZero() {
		ver = [3]uint32(parsed)
	}
	devicePropsMu.Lock()
	defer devicePropsMu.Unlock()
	store.SetOSInfo(deviceName, ver)
}

// New initializes a WhatsApp client backed by <DataDir>/whatsmeow.db.
func New(ctx context.Context, cfg Config) (*Client, error) {
	if cfg.DataDir == "" {
		return nil, errors.New("wa: DataDir is required")
	}
	if err := os.MkdirAll(cfg.DataDir, 0o700); err != nil {
		return nil, fmt.Errorf("wa: create data dir: %w", err)
	}

	logger := cfg.Log
	if logger == nil {
		logger = slog.Default()
	}

	ensureSQLite3Driver()
	configureDeviceProps(cfg.DeviceName, cfg.Version)

	waLogger := newSlogAdapter(logger, "wa")
	dbPath := filepath.Join(cfg.DataDir, "whatsmeow.db")
	container, err := openSQLStoreContainer(ctx, buildSQLiteDSN(dbPath), waLogger.Sub("db"))
	if err != nil {
		return nil, err
	}

	return newClientWithContainer(ctx, cfg, logger, waLogger, container)
}

func newClientWithContainer(ctx context.Context, cfg Config, logger *slog.Logger, waLogger waLog.Logger, container deviceContainer) (*Client, error) {
	if logger == nil {
		logger = slog.Default()
	}
	if waLogger == nil {
		waLogger = newSlogAdapter(logger, "wa")
	}

	deviceStore, err := container.GetFirstDevice(ctx)
	if err != nil {
		_ = container.Close()
		return nil, fmt.Errorf("wa: load device store: %w", err)
	}

	nowFn := time.Now
	c := &Client{
		cfg:              cfg,
		log:              logger,
		waLogger:         waLogger,
		container:        container,
		now:              nowFn,
		removeHandlers:   removeHandlersAsync,
		presenceInterval: defaultPresenceInterval,
		healthInterval:   defaultHealthInterval,
	}
	if cfg.LIDs != nil {
		c.lids = newLIDMemo(cfg.LIDs, maxLIDMemoEntries)
	}
	c.contactsDebounce = newDebouncer(defaultContactsDebounce, stdAfterFunc, func() {
		if c.cfg.Handlers.OnContactsChanged != nil {
			c.cfg.Handlers.OnContactsChanged()
		}
	})

	waClient := whatsmeow.NewClient(deviceStore, waLogger.Sub("client"))
	waClient.EnableAutoReconnect = true
	c.wa = waClient
	waClient.AddEventHandler(c.boundHandler(waClient))

	conn := model.ConnUnpaired
	var me *model.Me
	if deviceStore.ID != nil {
		conn = model.ConnDisconnected
		me = meFromDevice(deviceStore)
	}
	c.status = model.Status{
		Conn:     conn,
		Me:       me,
		Since:    nowFn().UnixMilli(),
		Online:   false,
		Version:  cfg.Version,
		Platform: cfg.Platform,
	}

	return c, nil
}

func meFromDevice(dev *store.Device) *model.Me {
	if dev == nil || dev.ID == nil {
		return nil
	}
	nonAD := dev.ID.ToNonAD()
	return &model.Me{
		JID:   nonAD.String(),
		Name:  dev.PushName,
		Phone: nonAD.User,
	}
}

// Start connects to WhatsApp if already paired, and runs background presence
// refresh (10 min) and connection health monitoring loops until Close or ctx
// cancellation.
func (c *Client) Start(ctx context.Context) error {
	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		return errors.New("wa: client closed")
	}
	if c.started {
		c.mu.Unlock()
		return nil
	}
	runCtx, runCancel := context.WithCancel(ctx)
	c.runCtx = runCtx
	c.runCancel = runCancel
	c.started = true
	cli := c.wa
	paired := cli != nil && cli.Store != nil && cli.Store.ID != nil && !cli.Store.Deleted
	c.wg.Add(2)
	c.mu.Unlock()

	go c.presenceLoop(runCtx)
	go c.healthLoop(runCtx)

	if !paired {
		c.setStatus(model.ConnUnpaired, "")
		return nil
	}

	cli.BackgroundEventCtx = runCtx
	cli.EnableAutoReconnect = true
	cli.InitialAutoReconnect = true
	c.setStatus(model.ConnConnecting, "")

	if err := cli.Connect(); err != nil {
		c.mu.Lock()
		if c.disconnectedAt.IsZero() {
			c.disconnectedAt = c.now()
			c.warnedLongDisc = false
		}
		c.mu.Unlock()
		c.setStatus(model.ConnDisconnected, err.Error())
		return fmt.Errorf("wa: connect: %w", err)
	}
	return nil
}

// Status returns a copy of the current connection status.
func (c *Client) Status() model.Status {
	c.mu.Lock()
	defer c.mu.Unlock()
	return cloneStatus(c.status)
}

func cloneStatus(s model.Status) model.Status {
	if s.Me != nil {
		meCopy := *s.Me
		s.Me = &meCopy
	}
	return s
}

func sameMe(a, b *model.Me) bool {
	if a == nil && b == nil {
		return true
	}
	if a == nil || b == nil {
		return false
	}
	return *a == *b
}

func (c *Client) setStatus(conn, lastError string) {
	c.mu.Lock()
	prevMe := c.status.Me
	var nextMe *model.Me
	if conn != model.ConnUnpaired && conn != model.ConnLoggedOut && c.wa != nil && c.wa.Store != nil && c.wa.Store.ID != nil {
		nextMe = meFromDevice(c.wa.Store)
	}
	changed := c.status.Conn != conn || c.status.LastError != lastError || !sameMe(prevMe, nextMe)
	if c.status.Conn != conn {
		c.status.Since = c.now().UnixMilli()
	}
	c.status.Conn = conn
	c.status.LastError = lastError
	c.status.Online = conn == model.ConnConnected
	c.status.Me = nextMe
	snapshot := cloneStatus(c.status)
	c.mu.Unlock()

	if changed && c.cfg.Handlers.OnStatus != nil {
		c.cfg.Handlers.OnStatus(snapshot)
	}
}

func (c *Client) refreshMe() {
	c.mu.Lock()
	conn := c.status.Conn
	lastErr := c.status.LastError
	c.mu.Unlock()
	c.setStatus(conn, lastErr)
}

func (c *Client) isPaired() bool {
	c.mu.Lock()
	defer c.mu.Unlock()
	return c.wa != nil && c.wa.Store != nil && c.wa.Store.ID != nil && !c.wa.Store.Deleted
}

// Reconnect forces a reconnection if paired.
func (c *Client) Reconnect() {
	c.mu.Lock()
	if c.closed || c.wa == nil || c.wa.Store == nil || c.wa.Store.ID == nil || c.wa.Store.Deleted {
		c.mu.Unlock()
		return
	}
	cli := c.wa
	if cli.IsConnected() {
		c.mu.Unlock()
		c.log.Info("resetting whatsapp connection")
		cli.ResetConnection()
		return
	}
	c.wg.Add(1)
	c.mu.Unlock()

	c.setStatus(model.ConnConnecting, "")
	go func() {
		defer c.wg.Done()
		cli.EnableAutoReconnect = true
		cli.InitialAutoReconnect = true
		if err := cli.Connect(); err != nil && !errors.Is(err, whatsmeow.ErrAlreadyConnected) {
			c.log.Warn("whatsapp reconnect failed", "error", err)
			c.setStatus(model.ConnDisconnected, err.Error())
		}
	}()
}

// Logout unlinks the device from WhatsApp, deletes local session data, and
// transitions back to unpaired.
func (c *Client) Logout(ctx context.Context) error {
	c.CancelPair()

	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()

	var logoutErr error
	if cli != nil && cli.Store != nil && cli.Store.ID != nil {
		if cli.IsConnected() {
			if err := cli.Logout(ctx); err != nil {
				c.log.Warn("remote logout failed, clearing local device", "error", err)
				logoutErr = fmt.Errorf("wa: remote logout: %w", err)
			}
		}
		cli.Disconnect()
		if !cli.Store.Deleted {
			if err := cli.Store.Delete(ctx); err != nil && logoutErr == nil {
				logoutErr = fmt.Errorf("wa: delete local device: %w", err)
			}
		}
	}

	c.resetDevice()
	c.setStatus(model.ConnUnpaired, "")
	if c.cfg.Handlers.OnDisconnected != nil {
		c.cfg.Handlers.OnDisconnected()
	}
	return logoutErr
}

// Close disconnects WhatsApp, stops background goroutines, and closes the DB.
func (c *Client) Close() error {
	c.mu.Lock()
	if c.closed {
		c.mu.Unlock()
		return nil
	}
	c.closed = true
	pairCancel := c.pairCancel
	c.pairCancel = nil
	runCancel := c.runCancel
	cli := c.wa
	c.mu.Unlock()

	if pairCancel != nil {
		pairCancel()
	}
	if runCancel != nil {
		runCancel()
	}
	c.contactsDebounce.Stop()

	if cli != nil {
		cli.Disconnect()
	}
	c.wg.Wait()

	if c.container != nil {
		if err := c.container.Close(); err != nil {
			return fmt.Errorf("wa: close container: %w", err)
		}
	}
	return nil
}

// resetDevice swaps in a fresh whatsmeow.Client backed by a new Device after
// logout or remote unlinking (whatsmeow marks deleted devices unusable).
func (c *Client) resetDevice() {
	c.mu.Lock()
	if c.closed || c.container == nil {
		c.mu.Unlock()
		return
	}
	old := c.wa
	newDev := c.container.NewDevice()
	cli := whatsmeow.NewClient(newDev, c.waLogger.Sub("client"))
	cli.EnableAutoReconnect = true
	if c.runCtx != nil {
		cli.BackgroundEventCtx = c.runCtx
	}
	c.wa = cli
	cli.AddEventHandler(c.boundHandler(cli))
	remove := c.removeHandlers
	c.mu.Unlock()
	c.groups.invalidate()
	// The old client's handler is already inert (boundHandler ignores events
	// once the client is no longer c.wa). Detach it outside c.mu and never
	// synchronously: resetDevice runs inside whatsmeow's dispatchEvent, which
	// holds eventHandlersLock.RLock, while RemoveEventHandlers needs the write lock.
	if old != nil && remove != nil {
		remove(old)
	}
}

// removeHandlersAsync detaches all handlers from old on a separate goroutine so
// it can never self-deadlock against an in-flight dispatchEvent read lock.
func removeHandlersAsync(old *whatsmeow.Client) {
	go old.RemoveEventHandlers()
}

// boundHandler returns an event handler tied to one specific whatsmeow.Client.
// Events from a client that has been replaced (e.g. after logout) are ignored.
func (c *Client) boundHandler(cli *whatsmeow.Client) func(any) {
	return func(raw any) {
		c.mu.Lock()
		current := c.wa
		c.mu.Unlock()
		if current != cli {
			return
		}
		c.handleEvent(raw)
	}
}

func (c *Client) eventContext() context.Context {
	c.mu.Lock()
	ctx := c.runCtx
	c.mu.Unlock()
	if ctx != nil {
		return ctx
	}
	return context.Background()
}

func (c *Client) waLIDLookup(ctx context.Context, lid types.JID) (types.JID, error) {
	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()
	if cli == nil || cli.Store == nil || cli.Store.LIDs == nil {
		return types.EmptyJID, nil
	}
	return cli.Store.LIDs.GetPNForLID(ctx, lid)
}

func (c *Client) sendAvailablePresence(ctx context.Context) {
	c.mu.Lock()
	cli := c.wa
	c.mu.Unlock()
	if cli == nil || !cli.IsConnected() || !cli.IsLoggedIn() {
		return
	}
	if err := cli.SendPresence(ctx, types.PresenceAvailable); err != nil {
		if errors.Is(err, whatsmeow.ErrNoPushName) {
			c.log.Debug("skipping available presence until push name is known")
			return
		}
		c.log.Warn("failed to send available presence", "error", err)
	}
}

func (c *Client) presenceLoop(ctx context.Context) {
	defer c.wg.Done()
	ticker := time.NewTicker(c.presenceInterval)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			c.sendAvailablePresence(ctx)
		}
	}
}

func (c *Client) healthLoop(ctx context.Context) {
	defer c.wg.Done()
	ticker := time.NewTicker(c.healthInterval)
	defer ticker.Stop()
	for {
		select {
		case <-ctx.Done():
			return
		case <-ticker.C:
			c.checkHealth()
		}
	}
}

func (c *Client) checkHealth() {
	c.mu.Lock()
	discAt := c.disconnectedAt
	conn := c.status.Conn
	paired := c.wa != nil && c.wa.Store != nil && c.wa.Store.ID != nil && !c.wa.Store.Deleted
	shouldWarn := paired && conn == model.ConnDisconnected && !discAt.IsZero() && !c.warnedLongDisc && c.now().Sub(discAt) >= disconnectWarnAfter
	if shouldWarn {
		c.warnedLongDisc = true
	}
	c.mu.Unlock()

	if shouldWarn {
		c.log.Warn("whatsapp disconnected for more than 2 minutes", "since", discAt)
	}
}

const maxPushNameEntries = 20000

// recordMessagePushName extracts the sender's push name from an incoming
// message (any non-own, non-broadcast message, content or not).
func (c *Client) recordMessagePushName(ctx context.Context, evt *events.Message) {
	if evt == nil || evt.Info.PushName == "" || shouldIgnoreSource(evt.Info.MessageSource) {
		return
	}
	id, ok := normalizeIdentity(ctx, evt.Info.MessageSource, c.waLIDLookup, c.lids)
	if !ok || id.SenderID == "" {
		return
	}
	if sender, err := types.ParseJID(id.SenderID); err == nil && c.isSelf(sender) {
		return
	}
	c.notePushName(id.SenderID, evt.Info.PushName)
}

func (c *Client) handleEvent(raw any) {
	ctx := c.eventContext()

	switch evt := raw.(type) {
	case *events.ChatPresence:
		sig, ok := typingFromEvent(ctx, evt, c.now(), c.waLIDLookup, c.lids)
		if ok && c.cfg.Handlers.OnTyping != nil {
			c.cfg.Handlers.OnTyping(sig)
		}

	case *events.Message:
		c.recordMessagePushName(ctx, evt)
		sig, ok := messageFromEvent(ctx, evt, c.now(), c.waLIDLookup, c.lids)
		if ok && c.cfg.Handlers.OnMessage != nil {
			c.cfg.Handlers.OnMessage(sig)
		}

	case *events.PairSuccess:
		c.mu.Lock()
		var name string
		cli := c.wa
		if cli != nil {
			cli.EnableAutoReconnect = true
			cli.InitialAutoReconnect = true
			if cli.Store != nil {
				name = cli.Store.PushName
			}
		}
		c.mu.Unlock()

		if c.lids != nil && !evt.ID.IsEmpty() && !evt.LID.IsEmpty() {
			_, _ = normalizeJID(ctx, evt.ID, evt.LID, c.waLIDLookup, c.lids)
		}

		nonAD := evt.ID.ToNonAD()
		me := model.Me{
			JID:   nonAD.String(),
			Name:  name,
			Phone: nonAD.User,
		}
		c.log.Info("whatsapp paired", "jid", maskPhone(me.JID))
		if c.cfg.Handlers.OnPairSuccess != nil {
			c.cfg.Handlers.OnPairSuccess(me)
		}

	case *events.PairError:
		errMsg := "pairing failed"
		if evt.Error != nil {
			errMsg = evt.Error.Error()
		}
		c.log.Warn("whatsapp pair error", "error", errMsg)
		c.mu.Lock()
		qrActive := c.qrActive
		c.mu.Unlock()
		if !qrActive && !c.isPaired() {
			c.setStatus(model.ConnUnpaired, errMsg)
		}

	case *events.Connected:
		c.mu.Lock()
		c.disconnectedAt = time.Time{}
		c.warnedLongDisc = false
		if c.wa != nil {
			c.wa.EnableAutoReconnect = true
			c.wa.InitialAutoReconnect = true
		}
		closed := c.closed
		if !closed {
			c.wg.Add(1)
		}
		c.mu.Unlock()

		c.sendAvailablePresence(ctx)
		c.setStatus(model.ConnConnected, "")
		if !closed {
			go func() {
				defer c.wg.Done()
				c.syncOnConnect(ctx)
			}()
		}

	case *events.PushName:
		if canonical, _ := normalizeJID(ctx, evt.JID, evt.JIDAlt, c.waLIDLookup, c.lids); canonical != "" && !c.isSelf(evt.JID) {
			c.notePushName(canonical, evt.NewPushName)
		}
		if c.lids != nil && !evt.JID.IsEmpty() && !evt.JIDAlt.IsEmpty() {
			_, _ = normalizeJID(ctx, evt.JID, evt.JIDAlt, c.waLIDLookup, c.lids)
		}
		c.mu.Lock()
		cli := c.wa
		c.mu.Unlock()
		if cli != nil && cli.Store != nil && cli.Store.ID != nil && evt.JID.ToNonAD() == cli.Store.ID.ToNonAD() {
			c.refreshMe()
			c.sendAvailablePresence(ctx)
		}
		c.contactsDebounce.Trigger()

	case *events.PushNameSetting:
		c.refreshMe()
		c.sendAvailablePresence(ctx)

	case *events.GroupInfo, *events.JoinedGroup:
		c.groups.invalidate()
		c.contactsDebounce.Trigger()

	case *events.Contact:
		c.contactsDebounce.Trigger()

	case *events.Disconnected:
		if !c.isPaired() {
			c.mu.Lock()
			wasCodePairing := c.status.Conn == model.ConnPairing && !c.qrActive
			c.mu.Unlock()
			if wasCodePairing {
				c.setStatus(model.ConnUnpaired, "pairing timed out")
			}
			return
		}
		c.mu.Lock()
		if c.disconnectedAt.IsZero() {
			c.disconnectedAt = c.now()
			c.warnedLongDisc = false
		}
		c.mu.Unlock()
		c.setStatus(model.ConnDisconnected, "")
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}

	case *events.LoggedOut:
		c.log.Warn("whatsapp logged out", "on_connect", evt.OnConnect, "reason", evt.Reason.String())
		c.mu.Lock()
		cli := c.wa
		c.disconnectedAt = time.Time{}
		c.warnedLongDisc = false
		c.mu.Unlock()

		if cli != nil && cli.Store != nil && cli.Store.ID != nil && !cli.Store.Deleted {
			if err := cli.Store.Delete(ctx); err != nil && !errors.Is(err, store.ErrDeviceDeleted) {
				c.log.Warn("failed to delete device store on logout", "error", err)
			}
		}
		c.resetDevice()
		c.setStatus(model.ConnLoggedOut, evt.Reason.String())
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}

	case *events.StreamReplaced:
		c.log.Warn("whatsapp stream replaced by another session")
		c.mu.Lock()
		c.disconnectedAt = time.Time{}
		c.warnedLongDisc = false
		c.mu.Unlock()
		c.setStatus(model.ConnDisconnected, "stream replaced")
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}

	case *events.KeepAliveTimeout:
		c.log.Warn("whatsapp keepalive timeout", "error_count", evt.ErrorCount, "last_success", evt.LastSuccess)
		if evt.ErrorCount >= keepAliveResetThreshold {
			c.mu.Lock()
			cli := c.wa
			c.mu.Unlock()
			if cli != nil && cli.IsConnected() {
				c.log.Warn("forcing whatsapp reconnect after repeated keepalive timeouts", "error_count", evt.ErrorCount)
				cli.ResetConnection()
			}
		}

	case *events.KeepAliveRestored:
		c.log.Info("whatsapp keepalive restored")

	case *events.ConnectFailure:
		c.log.Error("whatsapp connect failure", "reason", evt.Reason.String(), "message", evt.Message)
		c.setStatus(model.ConnDisconnected, evt.PermanentDisconnectDescription())
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}

	case *events.ClientOutdated:
		c.log.Error("whatsapp client outdated")
		c.setStatus(model.ConnDisconnected, evt.PermanentDisconnectDescription())
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}

	case *events.TemporaryBan:
		c.log.Error("whatsapp temporary ban", "reason", evt.String())
		c.setStatus(model.ConnDisconnected, evt.PermanentDisconnectDescription())
		if c.cfg.Handlers.OnDisconnected != nil {
			c.cfg.Handlers.OnDisconnected()
		}
	}
}

// slogAdapter bridges whatsmeow's waLog.Logger interface onto log/slog.
type slogAdapter struct {
	log *slog.Logger
	mod string
}

func newSlogAdapter(log *slog.Logger, mod string) waLog.Logger {
	return &slogAdapter{log: log, mod: mod}
}

func (s *slogAdapter) Errorf(msg string, args ...any) {
	s.log.Error(maskPhonesInText(fmt.Sprintf(msg, args...)), "module", s.mod)
}

func (s *slogAdapter) Warnf(msg string, args ...any) {
	s.log.Warn(maskPhonesInText(fmt.Sprintf(msg, args...)), "module", s.mod)
}

func (s *slogAdapter) Infof(msg string, args ...any) {
	s.log.Info(maskPhonesInText(fmt.Sprintf(msg, args...)), "module", s.mod)
}

func (s *slogAdapter) Debugf(msg string, args ...any) {
	s.log.Debug(maskPhonesInText(fmt.Sprintf(msg, args...)), "module", s.mod)
}

func (s *slogAdapter) Sub(module string) waLog.Logger {
	return &slogAdapter{log: s.log, mod: s.mod + "/" + module}
}
