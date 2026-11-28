# Görev C — core/wa (whatsmeow adaptörü)

Yazacağın dizin: `core/wa/`. ARCHITECTURE §2, §4, §10 birebir. whatsmeow kaynağı: `$(go env GOMODCACHE)/go.mau.fi/whatsmeow@*/`
— imzaları oradan doğrula (SendPresence/SubscribePresence ctx alıyor, PairPhone, GetQRChannel, Store.LIDs, Store.Contacts, GetJoinedGroups).

```go
package wa
type LIDCache interface {                       // store.Store bunu sağlayacak
    PutLIDMapping(ctx context.Context, lid, pn string) error
    ResolveLID(ctx context.Context, lid string) (string, bool, error)
}
type Handlers struct {
    OnTyping   func(model.TypingSignal)
    OnMessage  func(model.MessageSignal)
    OnStatus   func(model.Status)
    OnQR       func(code string)
    OnPairCode func(code string)
    OnPairSuccess func(me model.Me)
    OnContactsChanged func()
    OnDisconnected func()                      // engine.Disconnected için
}
type Config struct { DataDir string; Platform, Version string; Log *slog.Logger; LIDs LIDCache; Handlers Handlers; DeviceName string /* "Who Writes" */ }
func New(ctx context.Context, cfg Config) (*Client, error)   // <DataDir>/whatsmeow.db, store.RegisterDriver/DSN KULLANMA — kendi içinde aynı DSN'i kur: driver adı "sqlite3" (store paketi Register eder; sen de `modernc.org/sqlite` import edip sync.Once ile "sqlite3" adıyla kaydetmeyi dene, zaten kayıtlıysa panik yapmadan geç — `sql.Drivers()` kontrolü)
func (c *Client) Start(ctx context.Context) error            // eşleşmişse bağlan; presence yenileme (10 dk); health izleme
func (c *Client) Status() model.Status
func (c *Client) PairQR(ctx context.Context) error           // QR kanalını OnQR'a aktar, başarıda OnPairSuccess
func (c *Client) PairCode(ctx context.Context, phone string) error // telefon numarası doğrula (yalnız rakam, 8–15), Connect → PairPhone(…, true, whatsmeow.PairClientChrome, "Chrome (Linux)") → OnPairCode
func (c *Client) CancelPair()
func (c *Client) Logout(ctx context.Context) error
func (c *Client) Reconnect()
func (c *Client) Contacts(ctx context.Context) ([]model.Contact, error)       // kişiler + katıldığın gruplar (ID, Name, PushName, Phone, IsGroup, LID)
func (c *Client) GroupParticipants(ctx context.Context, groupID string) ([]model.Contact, error)
func (c *Client) Close() error
```
- Cihaz adı: `store.DeviceProps` ile os adı "Who Writes" (whatsmeow `store.SetOSInfo` veya DeviceProps; kaynağa bak).
- Olay işleme: `*events.ChatPresence` → TypingSignal (State composing/paused, Media "audio" ya da ""); `*events.Message` → MessageSignal
  (yalnızca içerik mesajları: reaksiyon, protokol (revoke/edit), poll update, keep, pin, ephemeral ayar, senderKeyDistribution-only mesajlar HARİÇ —
  `evt.Message` içinde gerçek içerik alanı var mı kontrolü yap; ViewOnce/Ephemeral sarmalayıcıları aç (`evt.UnwrapRaw()` veya alanlar));
  `IsFromMe`, `status@broadcast`, newsletter, broadcast list → yok say.
- Kimlik normalizasyonu §4: Sender PN → SenderAlt PN → `Store.LIDs.GetPNForLID` → LIDCache → LID. Bulunan eşlemeyi LIDCache'e yaz.
  DM'de ChatID de aynı normalizasyondan geçer (ChatID==SenderID). Cihaz ekini at (`ToNonAD()`).
- `*events.Connected` → SendPresence(available), durum connected, kişi senk. + OnContactsChanged. `*events.PushName`, `*events.Contact`, `*events.GroupInfo`, `*events.JoinedGroup` → OnContactsChanged (500ms debounce).
- `*events.Disconnected` → OnDisconnected, durum disconnected (whatsmeow `EnableAutoReconnect=true`). `*events.LoggedOut` → logged_out, cihazı sil.
  `*events.StreamReplaced` → disconnected + LastError. `*events.KeepAliveTimeout`/`KeepAliveRestored` loglanır.
- Saf dönüştürme fonksiyonlarını ayır ve test et: `typingFromEvent`, `messageFromEvent`, `isContentMessage`, `normalizeJID`, `validatePhone`.
  Testlerde events yapılarını elle kur (ağ yok). `Client` uçtan uca test gerektirmez ama derlenmeli.
