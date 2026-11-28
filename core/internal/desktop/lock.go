package desktop

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"time"

	"github.com/coder/websocket"
	"github.com/omerseyfettinozd/who-writes/core/api"
)

const lockFileName = "whowritesd.lock"

// ErrAlreadyRunning is returned by AcquireLock when another whowritesd process
// already holds the data-directory lock.
var ErrAlreadyRunning = errors.New("desktop: daemon already running")

// InstanceLock holds an OS-level advisory/exclusive lock on <dataDir>/whowritesd.lock.
type InstanceLock struct {
	file *os.File
	path string
}

// AcquireLock creates <dataDir> if necessary and acquires a non-blocking
// exclusive lock on <dataDir>/whowritesd.lock. Returns ErrAlreadyRunning when
// another process owns the lock.
func AcquireLock(dataDir string) (*InstanceLock, error) {
	if dataDir == "" {
		return nil, fmt.Errorf("desktop: dataDir is required for instance lock")
	}
	if err := os.MkdirAll(dataDir, 0o700); err != nil {
		return nil, fmt.Errorf("desktop: create data dir for lock: %w", err)
	}
	path := filepath.Join(dataDir, lockFileName)
	f, err := os.OpenFile(path, os.O_CREATE|os.O_RDWR, 0o600)
	if err != nil {
		return nil, fmt.Errorf("desktop: open lock file: %w", err)
	}
	if err := lockFile(f); err != nil {
		_ = f.Close()
		if errors.Is(err, ErrAlreadyRunning) {
			return nil, ErrAlreadyRunning
		}
		return nil, fmt.Errorf("desktop: acquire lock: %w", err)
	}

	// Best-effort PID record for diagnostics; keep the locked fd open.
	_ = f.Truncate(0)
	_, _ = f.Seek(0, 0)
	_, _ = fmt.Fprintf(f, "%d\n", os.Getpid())

	return &InstanceLock{file: f, path: path}, nil
}

// Unlock releases the OS lock and closes the lock file. Safe to call multiple times.
func (l *InstanceLock) Unlock() error {
	if l == nil || l.file == nil {
		return nil
	}
	f := l.file
	l.file = nil
	unlockErr := unlockFile(f)
	closeErr := f.Close()
	if unlockErr != nil {
		return fmt.Errorf("desktop: unlock file: %w", unlockErr)
	}
	if closeErr != nil {
		return fmt.Errorf("desktop: close lock file: %w", closeErr)
	}
	return nil
}

// ProbeRunningInstance reads <dataDir>/api.json and connects to the running
// daemon on 127.0.0.1:<port> (authenticating via WebSocket when a token is
// present, or verifying TCP reachability otherwise).
func ProbeRunningInstance(ctx context.Context, dataDir string) (int, error) {
	raw, err := os.ReadFile(filepath.Join(dataDir, "api.json"))
	if err != nil {
		return 0, fmt.Errorf("desktop: read api.json: %w", err)
	}
	var info api.DiscoveryFile
	if err := json.Unmarshal(raw, &info); err != nil {
		return 0, fmt.Errorf("desktop: decode api.json: %w", err)
	}
	if info.Port <= 0 || info.Port > 65535 {
		return 0, fmt.Errorf("desktop: invalid port %d in api.json", info.Port)
	}

	probeCtx, cancel := context.WithTimeout(ctx, 2*time.Second)
	defer cancel()

	if info.Token != "" {
		url := fmt.Sprintf("ws://127.0.0.1:%d/rpc", info.Port)
		conn, _, err := websocket.Dial(probeCtx, url, nil)
		if err != nil {
			return 0, fmt.Errorf("desktop: dial running daemon websocket: %w", err)
		}
		defer func() { _ = conn.CloseNow() }()

		authReq, err := json.Marshal(struct {
			JSONRPC string         `json:"jsonrpc"`
			ID      int            `json:"id"`
			Method  string         `json:"method"`
			Params  api.AuthParams `json:"params"`
		}{
			JSONRPC: "2.0",
			ID:      1,
			Method:  "auth",
			Params:  api.AuthParams{Token: info.Token},
		})
		if err != nil {
			return 0, fmt.Errorf("desktop: marshal auth probe: %w", err)
		}
		if err := conn.Write(probeCtx, websocket.MessageText, authReq); err != nil {
			return 0, fmt.Errorf("desktop: write auth probe: %w", err)
		}
		if _, _, err := conn.Read(probeCtx); err != nil {
			return 0, fmt.Errorf("desktop: read auth probe response: %w", err)
		}
		_ = conn.Close(websocket.StatusNormalClosure, "already running")
		return info.Port, nil
	}

	var d net.Dialer
	conn, err := d.DialContext(probeCtx, "tcp", fmt.Sprintf("127.0.0.1:%d", info.Port))
	if err != nil {
		return 0, fmt.Errorf("desktop: dial running daemon tcp: %w", err)
	}
	_ = conn.Close()
	return info.Port, nil
}
