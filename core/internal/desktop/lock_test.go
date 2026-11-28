package desktop

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"net/http/httptest"
	"net/url"
	"os"
	"path/filepath"
	"strconv"
	"testing"

	"github.com/omerseyfettinozd/who-writes/core/api"
)

func TestInstanceLockExclusive(t *testing.T) {
	dir := t.TempDir()

	first, err := AcquireLock(dir)
	if err != nil {
		t.Fatalf("first AcquireLock: %v", err)
	}

	// Second acquisition on the same dataDir must fail with ErrAlreadyRunning.
	second, err := AcquireLock(dir)
	if !errors.Is(err, ErrAlreadyRunning) {
		if second != nil {
			_ = second.Unlock()
		}
		t.Fatalf("second AcquireLock: got (%v, %v), want ErrAlreadyRunning", second, err)
	}

	if err := first.Unlock(); err != nil {
		t.Fatalf("Unlock: %v", err)
	}

	// Re-acquiring after Unlock must succeed.
	third, err := AcquireLock(dir)
	if err != nil {
		t.Fatalf("third AcquireLock after unlock: %v", err)
	}
	if err := third.Unlock(); err != nil {
		t.Fatalf("third Unlock: %v", err)
	}
}

func TestProbeRunningInstanceWebSocket(t *testing.T) {
	dir := t.TempDir()
	router := api.NewRouter(nil, nil)
	srv := api.NewServer(router, nil, dir, nil)

	ts := httptest.NewServer(srv.Handler())
	defer ts.Close()

	u, err := url.Parse(ts.URL)
	if err != nil {
		t.Fatalf("parse test server url: %v", err)
	}
	port, err := strconv.Atoi(u.Port())
	if err != nil {
		t.Fatalf("parse port: %v", err)
	}

	raw, err := json.Marshal(api.DiscoveryFile{Port: port, Token: srv.Token()})
	if err != nil {
		t.Fatalf("marshal api.json: %v", err)
	}
	if err := os.WriteFile(filepath.Join(dir, "api.json"), raw, 0o600); err != nil {
		t.Fatalf("write api.json: %v", err)
	}

	gotPort, err := ProbeRunningInstance(context.Background(), dir)
	if err != nil {
		t.Fatalf("ProbeRunningInstance: %v", err)
	}
	if gotPort != port {
		t.Fatalf("got port %d, want %d", gotPort, port)
	}
}

func TestProbeRunningInstanceTCPFallback(t *testing.T) {
	dir := t.TempDir()
	ts := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, _ *http.Request) {
		w.WriteHeader(http.StatusOK)
	}))
	defer ts.Close()

	u, _ := url.Parse(ts.URL)
	port, _ := strconv.Atoi(u.Port())
	raw, _ := json.Marshal(api.DiscoveryFile{Port: port})
	_ = os.WriteFile(filepath.Join(dir, "api.json"), raw, 0o600)

	gotPort, err := ProbeRunningInstance(context.Background(), dir)
	if err != nil {
		t.Fatalf("ProbeRunningInstance TCP: %v", err)
	}
	if gotPort != port {
		t.Fatalf("got port %d, want %d", gotPort, port)
	}
}
