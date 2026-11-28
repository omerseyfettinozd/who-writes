# Görev A — core/engine ve core/rules

Yazacağın dizinler: `core/engine/`, `core/engine/clocktest/`, `core/rules/`.

## engine (ARCHITECTURE §5 birebir)
API (bu imzalar sözleşme, değiştirme):
```go
package engine
type Timer interface{ Stop() bool }
type Clock interface{ Now() time.Time; AfterFunc(d time.Duration, f func()) Timer }
func SystemClock() Clock
type IDFunc func(t time.Time) string           // varsayılan: ULID (oklog/ulid/v2)
func New(clock Clock, timing model.Timing, newID IDFunc) *Engine   // newID nil ise ULID
func (e *Engine) Run(ctx context.Context) error                     // actor döngüsü; ctx bitince açık oturumları kapatmaz, sadece döner
func (e *Engine) Typing(sig model.TypingSignal)                     // kuyruğa koyar, bloklamaz
func (e *Engine) Message(sig model.MessageSignal)
func (e *Engine) Disconnected()                                     // açık oturumları unknown/disconnect ile kapatır
func (e *Engine) SetTiming(t model.Timing)
func (e *Engine) Events() <-chan model.EngineEvent                  // tamponlu (256)
func (e *Engine) Snapshot() []model.Session                         // açık oturumların kopyası (actor üzerinden, güvenli)
```
- Tek goroutine actor; girişler tamponlu kanal (1024). Zamanlayıcı geri çağrıları da actor kanalına mesaj olarak gelir;
  eski zamanlayıcıları **nesil sayacı** ile yok say (Stop başarısız olsa bile yanlış oturumu kapatmamalı).
- Tablodaki tüm geçişler, BLIP kuralı, `media="mixed"`, `TypedMs`, `Reason` değerleri, `LateMessageWindow` düzeltmesi
  (kapanmış ABANDONED/BLIP oturum için aynı anahtardan mesaj gelirse state=sent, reason=late_message, SessionCorrected).
  Düzeltme penceresi için kapanan oturumları anahtar başına son 1 tane tut, pencere geçince unut.
- `Events()` gönderimi: kanal doluysa actor bloklanır (olay kaybı yok); ctx iptalinde çık.
- `clocktest` paketi: `NewFake(start time.Time) *Fake` — `Now()`, `AfterFunc`, `Advance(d)` (sırayla zamanlayıcıları ateşler).

## rules (ARCHITECTURE §6 birebir)
```go
package rules
type Phase int  // PhaseTyping (yazıyor bildirimi kararı), PhaseGhost (oturum abandoned bittiğinde)
type Resolver struct{...}
func NewResolver() *Resolver
func (r *Resolver) SetRules(rs []model.Rule)        // eşzamanlı güvenli (RWMutex), indeksler: (group,contact), group, contact
func (r *Resolver) Decide(id model.Identity, media string, phase Phase, now time.Time, s model.Settings) model.Decision
type RateLimiter struct{...}                        // kayan 10 dk pencere, gönderen başına
func NewRateLimiter() *RateLimiter
func (l *RateLimiter) Allow(senderID string, now time.Time, limit int) bool   // izin verirse sayar
```
- Öncelik: participant > group > contact (grupta yalnızca ContactRulesApplyInGroups) > default.
- Decide hız sınırını **tüketmez**; servis gerçekten yeni bildirim göstereceği zaman `Allow` çağırır.
- Sessiz saat: `now.In(time.Local)` değil, verilen `now`'un kendi konumunu kullan; gece yarısını aşan pencere ve
  `Days` (pencerenin başladığı gün, 1=Pzt) doğru; VIP deler. PausedUntil (Unix ms) > now ise SuppressedBy="paused".
- `audio` veya `mixed` medya ve NotifyAudio=false → SuppressedBy="audio_disabled".
- Mode off → Record=false. Mode log → Record=true, bildirim yok.

## Testler (zorunlu, tablo tabanlı, sahte saat)
engine: her tablo satırı, timeout, paused→composing dönüşü, BLIP, mixed, geç mesaj düzeltmesi + pencere sonrası düzeltmeme,
Disconnected, iki farklı anahtarın birbirini etkilememesi, eski zamanlayıcının yeni oturumu kapatmaması, `go test -race` temiz.
rules: öncelik sırası, varsayılanlar, sessiz saat (gece yarısı aşan, gün filtresi, VIP), pause, audio, rate limit penceresi.
