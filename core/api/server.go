package api

import (
	"bytes"
	"context"
	"crypto/rand"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"log/slog"
	"net"
	"net/http"
	"os"
	"path/filepath"
	"sync"
	"time"

	"github.com/coder/websocket"
)

const (
	// DefaultPort is the preferred loopback TCP port for the desktop WebSocket API.
	DefaultPort = 47321

	// StatusUnauthorized is the WebSocket close code sent when auth fails (ARCHITECTURE §9).
	StatusUnauthorized websocket.StatusCode = 4401

	defaultPingInterval  = 30 * time.Second
	defaultAuthTimeout   = 10 * time.Second
	defaultWriteTimeout  = 10 * time.Second
	defaultReadLimitByte = 1 << 20 // 1 MiB
)

// DiscoveryFile is the JSON payload persisted to <dataDir>/api.json.
type DiscoveryFile struct {
	Port  int    `json:"port"`
	Token string `json:"token"`
}

// Server serves the JSON-RPC 2.0 Router and event stream over loopback WebSocket.
type Server struct {
	router       *Router
	events       func() (<-chan Event, func())
	dataDir      string
	log          *slog.Logger
	pingInterval time.Duration
	authTimeout  time.Duration
	writeTimeout time.Duration

	mu       sync.RWMutex
	token    string
	port     int
	baseCtx  context.Context
	baseStop context.CancelFunc
}

// NewServer constructs a WebSocket API Server. It binds to 127.0.0.1 when
// ListenAndServe is called and publishes connection info to <dataDir>/api.json.
func NewServer(r *Router, events func() (<-chan Event, func()), dataDir string, log *slog.Logger) *Server {
	if log == nil {
		log = slog.Default()
	}
	tok, _ := generateToken()
	return &Server{
		router:       r,
		events:       events,
		dataDir:      dataDir,
		log:          log,
		token:        tok,
		pingInterval: defaultPingInterval,
		authTimeout:  defaultAuthTimeout,
		writeTimeout: defaultWriteTimeout,
	}
}

// Token returns the active hex auth token once initialized.
func (s *Server) Token() string {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.token
}

// Port returns the bound TCP port once ListenAndServe has opened the listener.
func (s *Server) Port() int {
	s.mu.RLock()
	defer s.mu.RUnlock()
	return s.port
}

func (s *Server) ensureToken() (string, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	if s.token != "" {
		return s.token, nil
	}
	tok, err := generateToken()
	if err != nil {
		return "", err
	}
	s.token = tok
	return tok, nil
}

func generateToken() (string, error) {
	buf := make([]byte, 32)
	if _, err := rand.Read(buf); err != nil {
		return "", fmt.Errorf("api: generate auth token: %w", err)
	}
	return hex.EncodeToString(buf), nil
}

// Handler returns the HTTP handler serving /rpc (used by ListenAndServe and tests).
func (s *Server) Handler() http.Handler {
	return http.HandlerFunc(s.serveHTTP)
}

// ListenAndServe listens on 127.0.0.1:47321 (falling back to an ephemeral port
// if busy), atomically writes <dataDir>/api.json with mode 0600, serves
// WebSocket clients until ctx is cancelled, and removes api.json on shutdown.
func (s *Server) ListenAndServe(ctx context.Context) error {
	tok, err := s.ensureToken()
	if err != nil {
		return err
	}

	ln, err := net.Listen("tcp", fmt.Sprintf("127.0.0.1:%d", DefaultPort))
	if err != nil {
		ln, err = net.Listen("tcp", "127.0.0.1:0")
		if err != nil {
			return fmt.Errorf("api: listen loopback: %w", err)
		}
	}
	tcpAddr, ok := ln.Addr().(*net.TCPAddr)
	if !ok {
		_ = ln.Close()
		return fmt.Errorf("api: unexpected listener address %T", ln.Addr())
	}

	s.mu.Lock()
	s.port = tcpAddr.Port
	s.baseCtx, s.baseStop = context.WithCancel(ctx)
	s.mu.Unlock()

	var apiPath string
	if s.dataDir != "" {
		apiPath = filepath.Join(s.dataDir, "api.json")
		if err := writeAPIFile(apiPath, DiscoveryFile{Port: tcpAddr.Port, Token: tok}); err != nil {
			_ = ln.Close()
			return err
		}
		defer func() {
			if rmErr := os.Remove(apiPath); rmErr != nil && !errors.Is(rmErr, os.ErrNotExist) {
				s.log.Warn("failed to remove api.json", "path", apiPath, "error", rmErr)
			}
		}()
	}

	httpSrv := &http.Server{
		Handler:           s.Handler(),
		ReadHeaderTimeout: 10 * time.Second,
	}

	serveErr := make(chan error, 1)
	go func() {
		err := httpSrv.Serve(ln)
		if err != nil && !errors.Is(err, http.ErrServerClosed) {
			serveErr <- err
		}
		close(serveErr)
	}()

	s.log.Info("api websocket server listening", "addr", ln.Addr().String())

	select {
	case err := <-serveErr:
		s.cancelBase()
		if err != nil {
			return fmt.Errorf("api: serve: %w", err)
		}
		return nil
	case <-ctx.Done():
		s.cancelBase()
		shutCtx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
		defer cancel()
		_ = httpSrv.Shutdown(shutCtx)
		<-serveErr
		return nil
	}
}

func (s *Server) cancelBase() {
	s.mu.RLock()
	stop := s.baseStop
	s.mu.RUnlock()
	if stop != nil {
		stop()
	}
}

func (s *Server) connectionContext(reqCtx context.Context) (context.Context, context.CancelFunc) {
	s.mu.RLock()
	base := s.baseCtx
	s.mu.RUnlock()
	if base != nil {
		ctx, cancel := context.WithCancel(base)
		go func() {
			select {
			case <-reqCtx.Done():
				cancel()
			case <-ctx.Done():
			}
		}()
		return ctx, cancel
	}
	return context.WithCancel(reqCtx)
}

func (s *Server) serveHTTP(w http.ResponseWriter, r *http.Request) {
	if r.URL.Path != "/rpc" {
		http.NotFound(w, r)
		return
	}
	if len(r.Header.Values("Origin")) > 0 {
		http.Error(w, "origin not allowed", http.StatusForbidden)
		return
	}

	conn, err := websocket.Accept(w, r, &websocket.AcceptOptions{
		InsecureSkipVerify: true, // Origin header was already strictly rejected above.
	})
	if err != nil {
		s.log.Debug("websocket accept failed", "error", err)
		return
	}
	conn.SetReadLimit(defaultReadLimitByte)

	connCtx, connCancel := s.connectionContext(r.Context())
	defer connCancel()
	defer func() {
		_ = conn.CloseNow()
	}()

	var writeMu sync.Mutex
	writeText := func(data []byte) error {
		writeMu.Lock()
		defer writeMu.Unlock()
		wCtx, cancel := context.WithTimeout(connCtx, s.writeTimeout)
		defer cancel()
		return conn.Write(wCtx, websocket.MessageText, data)
	}

	if !s.authenticate(connCtx, conn, writeText) {
		return
	}

	var evCh <-chan Event
	var unsub func()
	if s.events != nil {
		evCh, unsub = s.events()
		defer unsub()
	}

	var wg sync.WaitGroup
	wg.Add(1)
	go func() {
		defer wg.Done()
		s.writeAndPingLoop(connCtx, connCancel, conn, evCh, writeText)
	}()

	for {
		_, data, err := conn.Read(connCtx)
		if err != nil {
			connCancel()
			break
		}
		if s.router == nil {
			continue
		}
		// Each request runs in its own goroutine so a slow method (pair.start)
		// cannot block others (pair.cancel). Responses carry the request id and
		// are written under the per-connection write lock.
		wg.Add(1)
		go func(data []byte) {
			defer wg.Done()
			resp := s.router.Handle(connCtx, data)
			if resp == nil {
				return
			}
			if err := writeText(resp); err != nil {
				connCancel()
			}
		}(data)
	}

	wg.Wait()
}

func (s *Server) authenticate(connCtx context.Context, conn *websocket.Conn, writeText func([]byte) error) bool {
	authCtx, cancel := context.WithTimeout(connCtx, s.authTimeout)
	defer cancel()

	_, data, err := conn.Read(authCtx)
	if err != nil {
		_ = conn.Close(StatusUnauthorized, "auth required")
		return false
	}

	trimmed := bytes.TrimSpace(data)
	var req rpcRequest
	if len(trimmed) == 0 || trimmed[0] != '{' || json.Unmarshal(trimmed, &req) != nil {
		_ = conn.Close(StatusUnauthorized, "invalid auth request")
		return false
	}
	if req.JSONRPC != "2.0" || req.Method != "auth" {
		_ = conn.Close(StatusUnauthorized, "first message must be auth")
		return false
	}

	var p AuthParams
	if decodeParams(req.Params, &p, true) != nil {
		_ = conn.Close(StatusUnauthorized, "invalid auth params")
		return false
	}

	expected := s.Token()
	if expected == "" || subtle.ConstantTimeCompare([]byte(p.Token), []byte(expected)) != 1 {
		_ = conn.Close(StatusUnauthorized, "invalid token")
		return false
	}

	if len(req.ID) > 0 {
		resp := encodeSuccess(req.ID, OKResult{OK: true})
		if err := writeText(resp); err != nil {
			return false
		}
	}
	return true
}

func (s *Server) writeAndPingLoop(
	connCtx context.Context,
	connCancel context.CancelFunc,
	conn *websocket.Conn,
	evCh <-chan Event,
	writeText func([]byte) error,
) {
	pingInterval := s.pingInterval
	if pingInterval <= 0 {
		pingInterval = defaultPingInterval
	}
	ticker := time.NewTicker(pingInterval)
	defer ticker.Stop()

	for {
		select {
		case <-connCtx.Done():
			return

		case ev, ok := <-evCh:
			if !ok {
				evCh = nil
				continue
			}
			payload, err := EncodeEvent(ev)
			if err != nil {
				s.log.Warn("failed to encode api event", "method", ev.Method, "error", err)
				continue
			}
			if err := writeText(payload); err != nil {
				connCancel()
				return
			}

		case <-ticker.C:
			pCtx, cancel := context.WithTimeout(connCtx, s.writeTimeout)
			err := conn.Ping(pCtx)
			cancel()
			if err != nil {
				connCancel()
				return
			}
		}
	}
}

func writeAPIFile(path string, info DiscoveryFile) error {
	dir := filepath.Dir(path)
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return fmt.Errorf("api: create data dir: %w", err)
	}
	data, err := json.Marshal(info)
	if err != nil {
		return fmt.Errorf("api: marshal api.json: %w", err)
	}

	tmp, err := os.CreateTemp(dir, "api.json.*.tmp")
	if err != nil {
		return fmt.Errorf("api: create temp api.json: %w", err)
	}
	tmpPath := tmp.Name()
	cleanup := true
	defer func() {
		if cleanup {
			_ = os.Remove(tmpPath)
		}
	}()

	if err := tmp.Chmod(0o600); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("api: chmod temp api.json: %w", err)
	}
	if _, err := tmp.Write(data); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("api: write temp api.json: %w", err)
	}
	if err := tmp.Sync(); err != nil {
		_ = tmp.Close()
		return fmt.Errorf("api: sync temp api.json: %w", err)
	}
	if err := tmp.Close(); err != nil {
		return fmt.Errorf("api: close temp api.json: %w", err)
	}

	if err := os.Rename(tmpPath, path); err != nil {
		// On Windows os.Rename may fail if destination exists; fall back to remove+rename.
		_ = os.Remove(path)
		if err2 := os.Rename(tmpPath, path); err2 != nil {
			return fmt.Errorf("api: rename api.json: %w", err)
		}
	}
	cleanup = false
	return nil
}
