# Görev G — core/cmd/whowritesd (masaüstü daemon) ve paketleme betikleri

Yazacağın dizinler: `core/cmd/whowritesd/`, `core/internal/desktop/`, `scripts/` (yeni dosyalar; check-go.sh'a dokunma).
`core/service`, `core/api`, `core/notify` hazır; onları kullan, değiştirme.

- Veri dizini ARCHITECTURE §3.2 (Linux XDG, Windows %APPDATA%\WhoWrites). Log: `logs/core.log`, döndürme 5×2 MB (kendi küçük rotator'ın; harici bağımlılık ekleme), ayrıca stderr.
- Tek örnek: veri dizininde kilit (Linux `flock` — golang.org/x/sys/unix; Windows `LockFileEx` — golang.org/x/sys/windows; ikisi de zaten go.sum'da).
  İkinci örnek: api.json'daki porta bağlanıp çık (kod 0, "zaten çalışıyor").
- Bayraklar: `--data-dir`, `--no-tray`, `--version`, `--install-autostart`, `--uninstall-autostart`, `--log-level`.
- Tray (fyne.io/systray): ikon (gömülü PNG/ICO — `core/internal/desktop/assets/` içinde 32px ve 16px; ikon yoksa Go ile programatik olarak
  DESIGN §6'ya uygun basit bir ikon üret ve dosyaya göm), menü: "Who Writes'ı aç" (yanındaki arayüz ikilisini başlat:
  Linux `WhoWrites` / `who-writes`, Windows `WhoWrites.exe` — bulunamazsa logla), ayraç, "1 saat duraklat"/"Devam et" (settings.pausedUntil),
  durum satırı (devre dışı öğe: "● Dinliyor" / "● Bağlanıyor" / "● Eşleşmemiş"), ayraç, "Çıkış". Tray kullanılamıyorsa (Linux SNI yok) tray'siz devam.
- Autostart: `settings.autostart` değiştiğinde uygula. Linux: `~/.config/autostart/who-writes.desktop` (XDG) — systemd kullanma.
  Windows: `HKCU\Software\Microsoft\Windows\CurrentVersion\Run` değeri "WhoWrites" = `"<exe yolu>" --minimized` (golang.org/x/sys/windows/registry).
- Bildirim: notify.NewSystem("Who Writes", <ikon yolu>), hata verirse Noop + uyarı logu.
- SIGINT/SIGTERM (Windows'ta console ctrl) → temiz kapanış.
- `scripts/build-desktop.sh`: `dist/` altına linux-amd64, linux-arm64, windows-amd64 (`whowritesd.exe`, `-H windowsgui` ile konsolsuz) ikilileri,
  `-trimpath -ldflags "-s -w -X main.version=<git describe>"`.
- Linux masaüstü dosyası şablonu `packaging/linux/who-writes.desktop` ve ikon.
## Doğrulama
`scripts/check-go.sh ./cmd/... ./internal/...` TEMIZ ve `scripts/build-desktop.sh` başarılı. Ayrıca `go run ./cmd/whowritesd --version`.
İzinli ek komut: scripts/build-desktop.sh, git (yalnızca `git describe`).
