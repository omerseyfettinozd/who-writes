# Görev F — core/service ve core/api

Yazacağın dizinler: `core/service/`, `core/api/`. Mevcut paketleri (model, engine, rules, store, wa, notify) **kullan, değiştirme**.
Önce bu paketlerin dışa açık API'lerini oku (`go doc ./engine`, `go doc ./store` …).

## service (ARCHITECTURE §3, §5–§8, §10)
```go
package service
type Options struct {
    DataDir, Platform, Version string
    Log *slog.Logger
    Notifier notify.Notifier          // nil → notify.NewNoop()
    Location *time.Location           // nil → time.Local
    Clock engine.Clock                // nil → engine.SystemClock()
}
type Service struct{...}
func New(ctx context.Context, o Options) (*Service, error)  // store.Open(<DataDir>/app.db), wa.New, engine.New, rules
func (s *Service) Run(ctx context.Context) error            // engine.Run + olay pompası + günlük Prune + wa.Start; ctx bitince temiz kapanış
func (s *Service) Close() error
func (s *Service) Subscribe() (<-chan api.Event, func())    // api olay yayını (çoklu abone, yavaş abone düşürülür ama bloklamaz)
// api.Backend arayüzünü uygular (aşağıda)
```
Olay akışı:
- wa.OnTyping → (rules.Decide PhaseTyping; Mode off ise engine'e HİÇ verme) → engine.Typing.
- wa.OnMessage → engine.Message. wa.OnDisconnected → engine.Disconnected. wa.OnStatus/QR/PairCode/PairSuccess/ContactsChanged → api olayları.
  ContactsChanged → wa.Contacts → store.UpsertContacts → `contacts.changed`.
- engine olayları:
  - TypingStarted: Decide(PhaseTyping). Record ise UpsertSession. NotifyTyping && RateLimiter.Allow → notifier.Show(Format typing), session.Notified=true.
  - TypingUpdated: Record ise UpsertSession; media değiştiyse ve gösterilmiş typing bildirimi varsa Show ile güncelle (hız sınırı tüketmeden).
  - SessionEnded: Record ise UpsertSession. state abandoned → Decide(PhaseGhost); NotifyGhost && (önceden bildirim gösterildiyse ya da Allow) → Show(ghost), değilse Dismiss.
    sent/blip/unknown → Dismiss.
  - SessionCorrected: UpsertSession + Dismiss.
  - Her durumda Record ise api `session.upsert` (SessionDTO, isimler store'dan çözülür).
- Health: connected değilken 2 dk dolunca (Clock.AfterFunc) health bildirimi; logged_out anında; connected olunca health Dismiss.
- Ayar değişince: engine.SetTiming, rules önbelleği; kural değişince Resolver.SetRules.
- Açılışta store.CloseDanglingSessions. Günde bir `Prune(now - RetentionDays)` (0 ise yapma).
- Kişi/grup isimleri bellek içi önbellekte (contacts.changed'de yenilenir) — bildirim metni için.

## api (ARCHITECTURE §9 birebir — yöntem adları, parametre ve sonuç alan adları, hata kodları)
```go
package api
type Event struct{ Method string; Params any }
type Backend interface { /* §9.1'deki her yöntem için bir Go metodu */ }
type Router struct{...}
func NewRouter(b Backend, log *slog.Logger) *Router
func (r *Router) Handle(ctx context.Context, request []byte) []byte   // JSON-RPC 2.0 zarfı; bildirim (id yok) ise nil; batch desteklemek zorunlu değil
type SessionDTO, ContactStatsDTO, OverviewDTO …                         // zamanlar Unix ms, §9.2 alan adları
func ToSessionDTO(row store.SessionRow) SessionDTO
// WebSocket sunucusu (yalnız masaüstü kullanır ama her platformda derlenir)
type Server struct{...}
func NewServer(r *Router, events func() (<-chan Event, func()), dataDir string, log *slog.Logger) *Server
func (s *Server) ListenAndServe(ctx context.Context) error
```
- Server: 127.0.0.1 üzerinde 47321'i dene, doluysa rastgele boş port; `<dataDir>/api.json` = `{"port":…, "token":<32 bayt crypto/rand hex>}` (0600, atomik yazma: tmp + rename),
  kapanışta sil. `/rpc` dışındaki yollar 404. `Origin` başlığı varsa 403. İlk mesaj `auth` değilse/yanlışsa 4401 ile kapat (sabit zamanlı karşılaştırma).
  Auth sonrası: istekleri Router'a, olayları JSON-RPC bildirimi olarak yaz. İstemci başına yazma kilidi, ping 30 sn.
- `data.export`: masaüstünde `<dataDir>/exports/who-writes-<tarih>.json|csv` yazıp yolu döndür; Options.Platform=="android" ise içerik döndür.
- `notify.test`: örnek oturumla Format edip Show.
- Parametre doğrulama hatası → -32602 ve anlamlı mesaj.

## Testler
- api: Router tablo testleri (sahte Backend): her yöntem adı, param hataları, bilinmeyen yöntem, bildirim. Server: httptest ile auth başarısı/başarısızlığı (4401),
  Origin reddi, istek/yanıt, olay iletimi, api.json içeriği ve izni.
- service: sahte wa yerine **arayüz** kullan — `service` içinde `waClient` arayüzü tanımla (wa.Client'ın kullandığın metotları) ve `New`'in
  iç kurucusu `newWithDeps(...)` testlerde sahte wa + clocktest saat + gerçek geçici store + kaydedici Notifier alsın.
  Senaryolar: yazıyor→gönderdi (Show sonra Dismiss), yazıyor→vazgeçti (ghost Show), mode ghost (typing yok, ghost var), mode off (kayıt yok),
  sessiz saat, hız sınırı, geç mesaj düzeltmesi (Dismiss), bağlantı kopması >2 dk health, logged_out.
