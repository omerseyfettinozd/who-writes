# Görev D — core/notify

Yazacağın dizin: `core/notify/`. ARCHITECTURE §7 ve DESIGN §4 birebir.

```go
package notify
type Notifier interface { Show(n model.Notification) error; Dismiss(key string) error; Close() error }
func NewNoop() Notifier
type CallbackFunc func(method string, payload []byte)          // method: "notify.show" | "notify.dismiss"
func NewCallback(f CallbackFunc) Notifier                        // mobil: JSON payload (Notification veya {"key":...})
func NewSystem(appName, iconPath string, log *slog.Logger) (Notifier, error)  // build tag'li: linux → D-Bus, windows → toast, diğer → Noop

// Metin üretimi (saf, test edilir)
type Names struct{ Sender, Chat string }                        // Chat yalnız grupta
func Format(kind string, s model.Session, names Names, lang string) model.Notification
func FormatHealth(conn string, lang string) model.Notification  // disconnected / logged_out metinleri
```
- Format metinleri DESIGN §4 tablosundaki Türkçe metinlerin birebir aynısı; `lang=="en"` için İngilizce karşılıkları
  ("✍️ Mehmet is typing…", "👀 Mehmet typed but didn't send", "14s typed · 21:42" …). Süre biçimi: < 60 sn "14 sn", ≥ 60 "2 dk 5 sn".
  Saat `HH:MM`, s.EndedAt (yoksa LastSignalAt) yerel saat. Key = Identity.Key(). Health key = model.HealthKey.
- Linux (`notify_linux.go`): godbus session bus, `org.freedesktop.Notifications.Notify` (app_name, replaces_id = aynı key'in son id'si,
  app_icon, summary, body, actions boş, hints: urgency (typing=1, ghost=2, health=1), "desktop-entry":"who-writes",
  "category":"im.received"; Silent ise "suppress-sound":true), expire_timeout: typing 30000, ghost 0 (sistem varsayılanı), health 0.
  `NotificationClosed` sinyalini dinleyip haritadan sil. Dismiss → `CloseNotification(id)`. Bus yoksa hata döndür (çağıran Noop'a düşer).
  Eşzamanlı güvenli.
- Windows (`notify_windows.go`): `git.sr.ht/~jackmordaunt/go-toast/v2` — AppID "WhoWrites"; kaynağı oku. Aynı key için yeniden gösterme
  ve kaldırma destekleniyorsa kullan; desteklenmiyorsa Show her seferinde yeni toast, Dismiss no-op + slog debug. Silent → sessiz ses ayarı.
- Diğer OS (`notify_other.go`): NewSystem → Noop.
## Testler
Format: tüm türler × (DM, grup) × (text, audio) × (tr, en), süre biçimleri, health metinleri. Callback: JSON yükleri.
Linux D-Bus için derleme + replaces_id eşleme mantığını ayrı saf yapıda test et (bus olmadan).
