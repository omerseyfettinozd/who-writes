// Command whowritesd is the desktop background daemon for Who Writes v2.
// It hosts the WhatsApp service, loopback JSON-RPC WebSocket API, native
// desktop notifications, system tray, and OS autostart management.
package main

import (
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"log/slog"
	"os"
	"os/signal"
	"runtime"
	"sync"
	"syscall"

	"github.com/omerseyfettinozd/who-writes/core/api"
	"github.com/omerseyfettinozd/who-writes/core/engine"
	"github.com/omerseyfettinozd/who-writes/core/internal/desktop"
	"github.com/omerseyfettinozd/who-writes/core/model"
	"github.com/omerseyfettinozd/who-writes/core/notify"
	"github.com/omerseyfettinozd/who-writes/core/service"
)

// version is injected at build time via -ldflags "-X main.version=<git describe>".
var version = "dev"

type cliOptions struct {
	dataDir            string
	noTray             bool
	showVersion        bool
	installAutostart   bool
	uninstallAutostart bool
	logLevel           string
	minimized          bool
}

type daemonDeps struct {
	autostart      desktop.AutostartManager
	clock          engine.Clock
	newTray        func(desktop.TrayOptions) desktop.Tray
	launchUI       func(daemonExe string, log *slog.Logger) error
	defaultDataDir func() (string, error)
	executable     func() (string, error)
}

func defaultDaemonDeps() daemonDeps {
	return daemonDeps{
		autostart:      desktop.NewAutostartManager(),
		clock:          engine.SystemClock(),
		newTray:        desktop.NewTray,
		launchUI:       desktop.LaunchUI,
		defaultDataDir: desktop.DefaultDataDir,
		executable:     os.Executable,
	}
}

func main() {
	os.Exit(run(context.Background(), os.Args[1:], os.Stdout, os.Stderr, defaultDaemonDeps()))
}

func parseFlags(args []string, stderr io.Writer) (cliOptions, error) {
	var opts cliOptions
	fs := flag.NewFlagSet("whowritesd", flag.ContinueOnError)
	fs.SetOutput(stderr)
	fs.StringVar(&opts.dataDir, "data-dir", "", "veri dizini (varsayılan: platform veri dizini)")
	fs.BoolVar(&opts.noTray, "no-tray", false, "sistem tepsisini devre dışı bırak")
	fs.BoolVar(&opts.showVersion, "version", false, "sürüm bilgisini yazdır ve çık")
	fs.BoolVar(&opts.installAutostart, "install-autostart", false, "otomatik başlatmayı kur ve çık")
	fs.BoolVar(&opts.uninstallAutostart, "uninstall-autostart", false, "otomatik başlatmayı kaldır ve çık")
	fs.StringVar(&opts.logLevel, "log-level", "info", "günlük seviyesi (debug, info, warn, error)")
	fs.BoolVar(&opts.minimized, "minimized", false, "arka planda simge durumunda başlat")

	if err := fs.Parse(args); err != nil {
		return cliOptions{}, err
	}
	return opts, nil
}

func run(ctx context.Context, args []string, stdout, stderr io.Writer, deps daemonDeps) int {
	opts, err := parseFlags(args, stderr)
	if err != nil {
		if errors.Is(err, flag.ErrHelp) {
			return 0
		}
		return 2
	}

	if opts.showVersion {
		_, _ = fmt.Fprintf(stdout, "whowritesd %s\n", version)
		return 0
	}

	if _, err := desktop.ParseLogLevel(opts.logLevel); err != nil {
		_, _ = fmt.Fprintf(stderr, "%v\n", err)
		return 2
	}

	if opts.installAutostart && opts.uninstallAutostart {
		_, _ = fmt.Fprintln(stderr, "--install-autostart ve --uninstall-autostart birlikte kullanılamaz")
		return 2
	}

	exePath := ""
	if deps.executable != nil {
		if exe, err := deps.executable(); err == nil {
			exePath = exe
		}
	}

	if opts.installAutostart {
		if err := desktop.ApplyAutostart(deps.autostart, true, exePath); err != nil {
			_, _ = fmt.Fprintf(stderr, "otomatik başlatma kurulamadı: %v\n", err)
			return 1
		}
		_, _ = fmt.Fprintln(stdout, "otomatik başlatma kuruldu")
		return 0
	}
	if opts.uninstallAutostart {
		if err := desktop.ApplyAutostart(deps.autostart, false, ""); err != nil {
			_, _ = fmt.Fprintf(stderr, "otomatik başlatma kaldırılamadı: %v\n", err)
			return 1
		}
		_, _ = fmt.Fprintln(stdout, "otomatik başlatma kaldırıldı")
		return 0
	}

	dataDir := opts.dataDir
	if dataDir == "" {
		dir, err := deps.defaultDataDir()
		if err != nil {
			_, _ = fmt.Fprintf(stderr, "veri dizini çözümlenemedi: %v\n", err)
			return 1
		}
		dataDir = dir
	}

	lock, err := desktop.AcquireLock(dataDir)
	if err != nil {
		if errors.Is(err, desktop.ErrAlreadyRunning) {
			if port, probeErr := desktop.ProbeRunningInstance(ctx, dataDir); probeErr == nil {
				_, _ = fmt.Fprintf(stdout, "Who Writes zaten çalışıyor (127.0.0.1:%d)\n", port)
			} else {
				_, _ = fmt.Fprintln(stdout, "Who Writes zaten çalışıyor")
			}
			return 0
		}
		_, _ = fmt.Fprintf(stderr, "örnek kilidi alınamadı: %v\n", err)
		return 1
	}
	defer func() { _ = lock.Unlock() }()

	log, logCloser, err := desktop.NewLogger(dataDir, opts.logLevel, stderr)
	if err != nil {
		_, _ = fmt.Fprintf(stderr, "günlük başlatılamadı: %v\n", err)
		return 1
	}
	defer func() { _ = logCloser.Close() }()

	log.Info("whowritesd starting", "version", version, "platform", runtime.GOOS, "dataDir", dataDir)

	iconPath, err := desktop.EnsureIconFile(dataDir)
	if err != nil {
		log.Warn("failed to write notification icon file; continuing without icon path", "error", err)
		iconPath = ""
	}

	notifier, err := notify.NewSystem("Who Writes", iconPath, log)
	if err != nil {
		log.Warn("system notifications unavailable; falling back to noop notifier", "error", err)
		notifier = notify.NewNoop()
	}

	svc, err := service.New(ctx, service.Options{
		DataDir:  dataDir,
		Platform: runtime.GOOS,
		Version:  version,
		Log:      log,
		Notifier: notifier,
		Clock:    deps.clock,
	})
	if err != nil {
		log.Error("failed to initialize core service", "error", err)
		_ = notifier.Close()
		return 1
	}
	defer func() {
		if closeErr := svc.Close(); closeErr != nil {
			log.Warn("service close returned error", "error", closeErr)
		}
	}()

	initialSettings, err := svc.SettingsGet(ctx)
	if err != nil {
		log.Warn("failed to load initial settings; using defaults", "error", err)
		initialSettings = model.DefaultSettings()
	}
	initialStatus, err := svc.Status(ctx)
	if err != nil {
		log.Warn("failed to read initial status", "error", err)
		initialStatus = model.Status{Conn: model.ConnUnpaired}
	}

	// Reconcile the OS autostart entry with the stored setting on every normal
	// start, so a fresh install with the default (autostart=true) really starts
	// at login. Runs with an explicit --data-dir are dev/test runs and must not
	// touch the user's session configuration.
	if opts.dataDir == "" {
		if err := desktop.ApplyAutostart(deps.autostart, initialSettings.Autostart, exePath); err != nil {
			log.Warn("failed to reconcile autostart setting", "enabled", initialSettings.Autostart, "error", err)
		}
	}

	trayCtrl := newTrayController(deps.clock, log, initialStatus.Conn, initialSettings.PausedUntil)
	backend := newDaemonBackend(svc, initialSettings, func(prev, next model.Settings) {
		if next.Autostart != prev.Autostart {
			if err := desktop.ApplyAutostart(deps.autostart, next.Autostart, exePath); err != nil {
				log.Warn("failed to apply autostart setting", "enabled", next.Autostart, "error", err)
			} else {
				log.Info("updated autostart setting", "enabled", next.Autostart)
			}
		}
		trayCtrl.HandleSettings(next)
	})
	trayCtrl.SetBackend(backend)

	router := api.NewRouter(backend, log)
	apiSrv := api.NewServer(router, svc.Subscribe, dataDir, log)

	sigCtx, sigStop := signal.NotifyContext(ctx, os.Interrupt, syscall.SIGTERM)
	defer sigStop()

	runCtx, runCancel := context.WithCancel(sigCtx)
	defer runCancel()

	var wg sync.WaitGroup

	var activeTray desktop.Tray
	if !opts.noTray && deps.newTray != nil {
		tr := deps.newTray(desktop.TrayOptions{
			DataDir:      dataDir,
			Log:          log,
			InitialState: trayCtrl.InitialState(),
			Callbacks: desktop.TrayCallbacks{
				OnOpenUI: func() {
					if deps.launchUI != nil {
						_ = deps.launchUI(exePath, log)
					}
				},
				OnTogglePause: func() {
					trayCtrl.TogglePause(runCtx)
				},
				OnQuit: func() {
					log.Info("quit requested from system tray")
					runCancel()
				},
			},
		})
		if err := tr.Start(runCtx); err != nil {
			if errors.Is(err, desktop.ErrTrayUnavailable) {
				log.Warn("system tray unavailable; continuing without tray", "error", err)
			} else {
				log.Warn("system tray failed to start; continuing without tray", "error", err)
			}
		} else {
			activeTray = tr
			trayCtrl.AttachTray(tr)
			evCh, unsub := svc.Subscribe()
			wg.Add(1)
			go func() {
				defer wg.Done()
				defer unsub()
				trayCtrl.WatchEvents(runCtx, evCh)
			}()
		}
	}

	errCh := make(chan error, 2)

	wg.Add(1)
	go func() {
		defer wg.Done()
		if err := svc.Run(runCtx); err != nil && !errors.Is(err, context.Canceled) {
			errCh <- fmt.Errorf("service: %w", err)
			runCancel()
		}
	}()

	wg.Add(1)
	go func() {
		defer wg.Done()
		if err := apiSrv.ListenAndServe(runCtx); err != nil && !errors.Is(err, context.Canceled) {
			errCh <- fmt.Errorf("api server: %w", err)
			runCancel()
		}
	}()

	<-runCtx.Done()
	log.Info("whowritesd shutting down")

	trayCtrl.Stop()
	if activeTray != nil {
		if err := activeTray.Close(); err != nil {
			log.Warn("failed to close system tray", "error", err)
		}
	}

	wg.Wait()
	close(errCh)

	var fatalErr error
	for err := range errCh {
		if err != nil {
			log.Error("daemon subsystem exited with error", "error", err)
			if fatalErr == nil {
				fatalErr = err
			}
		}
	}
	if fatalErr != nil {
		return 1
	}

	log.Info("whowritesd stopped cleanly")
	return 0
}
