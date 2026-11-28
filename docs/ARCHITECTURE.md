# Who Writes v2 — Mimari

> Bu belge **sözleşmedir**. Kod buna uymak zorunda; değişmesi gerekiyorsa önce bu belge güncellenir.

## 1. Amaç

WhatsApp'ta biri sana yazmaya başladığında ("yazıyor…") anında bildirim göndermek ve
**yazıp göndermeden vazgeçenleri** ("yazıp sildi") yakalamak. Windows, Linux ve Android'de çalışır.
Kişi/grup bazında muafiyet, sessiz saatler, geçmiş ve istatistik sunar.

## 2. Temel fikir

Ekran kazımak (eski v1) yerine uygulama WhatsApp'a **bağlı cihaz** (linked device) olarak
`go.mau.fi/whatsmeow` ile bağlanır. Sunucu bağlı cihazlara `<chatstate>` düğümleri yollar:
`composing` (yazıyor, `media="audio"` ise ses kaydediyor) ve `paused` (durdu).
whatsmeow bunları `*events.ChatPresence` olarak verir. **Sunucu bu sinyalleri yalnızca
"available" (çevrimiçi) durumundaki cihazlara gönderir**, bu yüzden bağlandıktan sonra
`SendPresence(ctx, types.PresenceAvailable)` çağrılır.

## 3. Bileşenler

```
who-writes/
├── core/                      Go modülü: github.com/omerseyfettinozd/who-writes/core
│   ├── engine/                Yazma oturumu durum makinesi (saf, I/O yok, sahte saat ile test)
│   ├── rules/                 Kural çözümleme (mod, sessiz saat, VIP, hız sınırı)
│   ├── store/                 Uygulama veritabanı (SQLite, modernc.org/sqlite, cgo YOK)
│   ├── wa/                    whatsmeow adaptörü → normalize edilmiş olaylar
│   ├── notify/                Notifier arayüzü + linux (D-Bus), windows (toast), callback (mobil)
│   ├── api/                   JSON-RPC 2.0 yönlendirici (taşıma bağımsız) + WebSocket sunucu
│   ├── service/               Hepsini birleştiren uygulama servisi (yaşam döngüsü)
│   ├── mobile/                gomobile bind paketi `wwmobile` (Android için)
│   └── cmd/whowritesd/        Masaüstü daemon (tray + autostart + WS API)
├── app/                       Compose Multiplatform (Gradle)
│   ├── shared/                commonMain: tema, ekranlar, ViewModel'ler, CoreClient arayüzü, modeller
│   ├── androidApp/            Android uygulaması, gömülü çekirdek, ön plan servisi
│   └── desktopApp/            Masaüstü JVM uygulaması (Windows/Linux), WebSocket istemcisi
└── docs/
```

### 3.1 Çalışma şekli

| Platform | Çekirdek nerede | Arayüz çekirdeğe nasıl ulaşır | Bildirimi kim gösterir |
|---|---|---|---|
| Linux | `whowritesd` arka plan süreci (systemd --user veya XDG autostart) | WebSocket `ws://127.0.0.1:<port>/rpc` + token | daemon, D-Bus `org.freedesktop.Notifications` |
| Windows | `whowritesd.exe` (HKCU\...\Run ile otomatik başlar) | aynı | daemon, Windows toast |
| Android | `.aar` olarak uygulamanın içinde, `CoreService` (foreground service) içinde | Süreç içi: `wwmobile.Call(method, paramsJSON)` + olay geri çağrısı | Kotlin, NotificationCompat |

Arayüz kapansa bile algılama sürer. Masaüstünde arayüz yalnızca bir istemcidir.
Telefon ve PC WhatsApp'a **ayrı bağlı cihaz** olarak bağlanır (WhatsApp en fazla 4 bağlı cihaza izin verir).

### 3.2 Veri dizini

- Linux: `$XDG_DATA_HOME/who-writes` (yoksa `~/.local/share/who-writes`)
- Windows: `%APPDATA%\WhoWrites`
- Android: `context.filesDir/core`

İçerik: `whatsmeow.db` (oturum anahtarları), `app.db` (uygulama verisi), `api.json`
(`{"port": 47321, "token": "<32 bayt hex>"}`, yalnızca masaüstü, izin 0600), `logs/core.log` (döner, 5×2 MB).

## 4. Normalize olaylar (wa → engine)

`wa` paketi whatsmeow olaylarını şu yapılara çevirir. Engine whatsmeow'u **hiç** import etmez.

```go
type Identity struct {
    ChatID   string // kanonik sohbet kimliği: DM için kişinin PN JID'i ("905xx@s.whatsapp.net"), grup için "...@g.us"
    SenderID string // kanonik gönderen: PN JID tercih edilir; çözülemezse LID ("...@lid")
    IsGroup  bool
}
type TypingSignal struct { Identity; State string /* "composing"|"paused" */; Media string /* ""|"audio" */; At time.Time }
type MessageSignal struct { Identity; At time.Time; MessageID string }
```

**Kimlik normalizasyonu (LID):** WhatsApp 2025'ten beri LID adresleme kullanıyor.
Sıra: `Sender` PN ise onu al → değilse `SenderAlt` PN ise onu al → değilse
`client.Store.LIDs.GetPNForLID(ctx, lid)` → hâlâ yoksa LID'i kullan. DM'lerde `ChatID == SenderID`.
Çözülen her LID↔PN eşlemesi `store` içinde önbelleğe yazılır, böylece aynı kişi iki ayrı kişi gibi görünmez.

**Filtreler:** `IsFromMe` olanlar (kendi diğer cihazların), `status@broadcast`, newsletter ve yayın listeleri yok sayılır.
Mesaj sinyali yalnızca gerçek içerik mesajlarında üretilir (protokol mesajları, reaksiyonlar, düzenlemeler, okundu bilgileri hariç;
ama **reaksiyon olmayan her içerik**: metin, medya, sticker, konum, kişi kartı, anket, ses dahil).

## 5. Yazma oturumu durum makinesi (engine)

Anahtar: `(ChatID, SenderID)`. Her anahtar için en fazla bir açık oturum.

### 5.1 Durumlar

```
            composing                    composing (yenile)
  IDLE ───────────────► COMPOSING ◄──────────────────────┐
                          │  │  └────────────────────────┘
                 paused   │  │ message
                          ▼  ▼
                       PAUSED ──message (grace içinde)──► SENT (kapalı)
                          │
              grace doldu │      expire doldu (COMPOSING'de)
                          ▼                │
                     ABANDONED ◄───────────┘  (kapalı)
```

### 5.2 Kurallar

| Olay | Durum | Sonuç |
|---|---|---|
| composing | IDLE | Yeni oturum: `startedAt=At`, `lastSignal=At`, `signals=1`, `media`. **TypingStarted** yayınla. `expireAt = At + ExpireAfter` |
| composing | COMPOSING | `lastSignal=At`, `signals++`, media değiştiyse güncelle (bir oturumda hem metin hem ses görüldüyse `media="mixed"`). `expireAt` yenile. **TypingUpdated** yayınla |
| composing | PAUSED | COMPOSING'e dön (aynı oturum), `pausedAt` temizle, grace iptal. **TypingUpdated** |
| paused | COMPOSING | PAUSED, `pausedAt=At`, `graceAt = At + SendGrace` |
| paused | IDLE/PAUSED | Yok say |
| message | COMPOSING/PAUSED | Oturumu `SENT` ile kapat. **SessionEnded(sent)** |
| message | IDLE | Yok say (yazma sinyali olmadan gelen mesaj) |
| zaman `graceAt` | PAUSED | `ABANDONED` ile kapat |
| zaman `expireAt` | COMPOSING | `ABANDONED` ile kapat (`reason="timeout"`) |
| bağlantı koptu | herhangi açık | `UNKNOWN` ile kapat, **bildirim yok** |

`ABANDONED` oturumlar için: `typedMs = (pausedAt ?? lastSignal) - startedAt`.
`typedMs < MinGhostTyping` **ve** `signals == 1` ise sonuç `ABANDONED` yerine `BLIP` olur
(çok kısa dokunuş, yanlış alarm; kaydedilir ama "yazıp sildi" bildirimi atılmaz).

**Gecikmeli mesaj toleransı:** Oturum kapandıktan sonra `LateMessageWindow` içinde aynı anahtardan mesaj gelirse
oturumun sonucu `ABANDONED → SENT` olarak **düzeltilir**, kayıt güncellenir, ghost bildirimi geri çekilir
(**SessionCorrected** olayı).

### 5.3 Varsayılan zamanlar (ayarlanabilir)

| Ad | Varsayılan | Anlam |
|---|---|---|
| `ExpireAfter` | 25 sn | Son composing'den sonra paused gelmezse vazgeçti say |
| `SendGrace` | 6 sn | paused'dan sonra mesajın gelmesi için bekleme |
| `MinGhostTyping` | 1500 ms | Bundan kısa tek sinyalli oturum BLIP |
| `LateMessageWindow` | 20 sn | Kapanıştan sonra gelen mesajla düzeltme penceresi |

### 5.4 Uygulama gereksinimleri

- `Clock` arayüzü (`Now()`, `AfterFunc(d, f) Timer`) enjekte edilir; testler sahte saatle deterministik.
- Engine tek goroutine'de (actor) çalışır; giriş bir kanal, eşzamanlılık kilidi yok, yarış yok.
- Çıkış: `chan EngineEvent` (`TypingStarted`, `TypingUpdated`, `SessionEnded`, `SessionCorrected`), her biri tam `Session` kopyası taşır.
- Oturum kimliği: ULID (zamana göre sıralanabilir).

```go
type Session struct {
    ID string; ChatID, SenderID string; IsGroup bool
    Media string            // "", "audio", "mixed"
    StartedAt, LastSignalAt time.Time; PausedAt, EndedAt *time.Time
    Signals int; TypedMs int64
    State string            // "composing"|"paused"|"sent"|"abandoned"|"blip"|"unknown"
    Reason string           // "", "paused", "timeout", "disconnect", "late_message"
}
```

## 6. Kurallar (rules)

### 6.1 Modlar
| Mod | Yazıyor bildirimi | Yazıp sildi bildirimi | Kaydet |
|---|---|---|---|
| `all` | ✔ | ✔ | ✔ |
| `ghost` | ✘ | ✔ | ✔ |
| `log` | ✘ | ✘ | ✔ |
| `off` | ✘ | ✘ | ✘ (hiç kaydetme) |

### 6.2 Hedefler ve öncelik (yüksekten düşüğe)
1. `participant` kuralı: belirli bir grupta belirli bir kişi (`group=<gid>, contact=<jid>`)
2. `group` kuralı: grubun tamamı (`group=<gid>`)
3. `contact` kuralı: kişi (DM'de her zaman; grupta yalnızca `settings.contactRulesApplyInGroups=true` ise)
4. Varsayılan: `settings.defaultDmMode` (varsayılan `all`) veya `settings.defaultGroupMode` (varsayılan `ghost`)

### 6.3 Bastırıcılar (mod bildirim izni verdikten sonra uygulanır)
- **Duraklat:** `settings.pausedUntil` gelecekteyse tüm bildirimler bastırılır (kayıt sürer).
- **Sessiz saatler:** `quietHours = {enabled, start:"00:00", end:"08:00", days:[1..7]}`, gece yarısını aşabilir.
  VIP listesindeki (`vip=true` olan kişi kuralları) kişiler sessiz saatleri deler.
- **Hız sınırı:** Bir gönderen için kayan 10 dk pencerede en fazla `settings.rateLimitPer10Min` (varsayılan 6) **yeni** bildirim.
  Aşılırsa bildirim atılmaz; mevcut bildirimin güncellenmesi serbesttir.
- **Ses kaydı:** `settings.notifyAudio=false` ise `media=audio` oturumları bildirim üretmez (kayıt sürer).

Çözümleme fonksiyonu saf olmalı: `Resolve(identity, media, now, settings, rules, rateState) Decision{Record, NotifyTyping, NotifyGhost, SuppressedBy string}`.

## 7. Bildirim davranışı

Her `(ChatID, SenderID)` için **tek bildirim kimliği** (`key`). Bildirimler yığılmaz, güncellenir.

| Olay | Eylem |
|---|---|
| TypingStarted (NotifyTyping) | `Show(key, kind=typing)` — "✍️ Mehmet yazıyor…" / grup: "✍️ Ahmet · Aile Grubu yazıyor…" / ses: "🎙️ Mehmet ses kaydediyor…" |
| SessionEnded(sent) | `Dismiss(key)` |
| SessionEnded(abandoned) (NotifyGhost) | `Show(key, kind=ghost)` — "👀 Mehmet yazdı ama göndermedi" + gövde "14 sn yazdı · 21:42" (ses: "🎙️ Mehmet ses kaydetti ama göndermedi") |
| SessionEnded(abandoned), NotifyGhost=false | `Dismiss(key)` |
| SessionEnded(blip/unknown) | `Dismiss(key)` |
| SessionCorrected (→sent) | `Dismiss(key)` |
| Bağlantı koptu > 2 dk / LoggedOut | `Show("health", kind=health)` — "Who Writes bağlantısı koptu" / "WhatsApp oturumu kapatıldı, yeniden eşleştir" |

```go
type Notification struct { Key, Kind, Title, Body, ChatID, SenderID string; Silent bool }
type Notifier interface { Show(n Notification) error; Dismiss(key string) error; Close() error }
```
- Linux: godbus ile `Notify` (`replaces_id` ile güncelleme, `CloseNotification` ile kapatma), uygulama adı "Who Writes", ikon yolu.
- Windows: `git.sr.ht/~jackmordaunt/go-toast/v2`, AppID "WhoWrites", aynı key için önceki toast'ı değiştirir (tag/group).
  Kaldırma desteklenmiyorsa ghost/typing güncellemesi yeni toast ile yapılır, Dismiss no-op olur ve bu loglanır.
- Mobil: `callback` notifier, olayı JSON olarak Kotlin'e iletir (`notify.show` / `notify.dismiss`).

## 8. Uygulama veritabanı (store, `app.db`)

modernc.org/sqlite, WAL, `foreign_keys=on`. whatsmeow sqlstore aynı sürücüyü kullanır:
`sql.Register("sqlite3", &sqlite.Driver{})` yapılır (adı "sqlite3" olmalı, whatsmeow diyalekti buna bakar)
ve DSN `file:<yol>?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)`.

Şema (sürümlü göçler, `schema_version` tablosu):
```sql
CREATE TABLE sessions(
  id TEXT PRIMARY KEY, chat_id TEXT NOT NULL, sender_id TEXT NOT NULL, is_group INTEGER NOT NULL,
  media TEXT NOT NULL DEFAULT '', state TEXT NOT NULL, reason TEXT NOT NULL DEFAULT '',
  started_at INTEGER NOT NULL, last_signal_at INTEGER NOT NULL, paused_at INTEGER, ended_at INTEGER,
  signals INTEGER NOT NULL, typed_ms INTEGER NOT NULL, notified INTEGER NOT NULL DEFAULT 0);
CREATE INDEX idx_sessions_started ON sessions(started_at DESC);
CREATE INDEX idx_sessions_sender ON sessions(sender_id, started_at DESC);
CREATE INDEX idx_sessions_chat ON sessions(chat_id, started_at DESC);
CREATE TABLE contacts(jid TEXT PRIMARY KEY, lid TEXT, name TEXT, push_name TEXT, is_group INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL);
CREATE TABLE rules(id TEXT PRIMARY KEY, group_id TEXT NOT NULL DEFAULT '', contact_id TEXT NOT NULL DEFAULT '',
  mode TEXT NOT NULL, vip INTEGER NOT NULL DEFAULT 0, updated_at INTEGER NOT NULL, UNIQUE(group_id, contact_id));
CREATE TABLE settings(key TEXT PRIMARY KEY, value TEXT NOT NULL); -- değer JSON
```
Zamanlar Unix milisaniye. Tutma süresi: `settings.retentionDays` (varsayılan 180), günde bir temizlik.
Açık oturumlar da yazılır (state=composing/paused) ve kapanınca güncellenir; açılışta açık kalmış kayıtlar `unknown` yapılır.

## 9. JSON-RPC API (sözleşme)

Taşıma: masaüstünde WebSocket (`ws://127.0.0.1:<port>/rpc`, ilk mesaj **zorunlu** `{"jsonrpc":"2.0","id":0,"method":"auth","params":{"token":"…"}}`,
yanlışsa bağlantı 4401 ile kapanır; yalnızca 127.0.0.1 dinlenir; `Origin` başlığı varsa reddedilir).
Android'de süreç içi: `wwmobile.Call(requestJSON) string` (aynı JSON-RPC zarfı) ve `EventSink.OnEvent(eventJSON)`.
Bütün alan adları camelCase, zamanlar Unix ms (int64).

### 9.1 Yöntemler

| Yöntem | Params | Sonuç |
|---|---|---|
| `auth` | `{token}` | `{ok:true}` |
| `status.get` | — | `Status` |
| `pair.start` | `{method:"qr"}` veya `{method:"code", phone:"905xxxxxxxxx"}` | `{ok:true}` (kod/QR olay olarak gelir) |
| `pair.cancel` | — | `{ok:true}` |
| `account.logout` | — | `{ok:true}` |
| `sessions.list` | `{filter?: "all"\|"ghost"\|"sent"\|"audio"\|"groups"\|"live", query?, chatId?, senderId?, before?: ms, beforeId?: string, limit?: int (vars. 50, max 200)}` | `{items: Session[], nextBefore: ms\|null, nextBeforeId?: string}` |
| `sessions.delete` | `{ids?: string[], all?: bool}` | `{deleted:int}` |
| `stats.overview` | `{sinceMs?}` | `{today:{total,ghost,sent,audio}, week:{…}, topGhosters: [{id,name,count}] (ilk 5)}` |
| `stats.contact` | `{id}` (kişi veya grup) | `{total, ghost, sent, audio, blip, avgTypedMs, longestTypedMs, hourHistogram:[24]int, dayHistogram:[7]int, lastSeenTypingAt}` |
| `contacts.list` | `{query?, kind?: "contact"\|"group"\|"all", limit?, offset?}` | `{items: Contact[]}` (her öğede `ghostCount`, `mode`, `vip`) |
| `groups.participants` | `{groupId}` | `{items: Contact[]}` |
| `rules.list` | — | `{items: Rule[]}` |
| `rules.set` | `Rule` (id yoksa oluşturur; `(groupId,contactId)` eşsiz) | `Rule` |
| `rules.delete` | `{id}` | `{ok:true}` |
| `settings.get` | — | `Settings` |
| `settings.set` | kısmi `Settings` | `Settings` |
| `notify.test` | `{kind:"typing"\|"ghost"}` | `{ok:true}` |
| `data.export` | `{format:"json"\|"csv"}` | `{path}` (masaüstü) / `{content}` (mobil) |

### 9.2 Tipler
```ts
Status   { conn: "unpaired"|"pairing"|"connecting"|"connected"|"disconnected"|"logged_out",
           me?: {jid, name, phone}, since: ms, lastError?: string, online: boolean,
           version: string, platform: "linux"|"windows"|"android" }
Session  { id, chatId, senderId, isGroup, chatName, senderName, media, state, reason,
           startedAt, lastSignalAt, pausedAt?, endedAt?, signals, typedMs, notified }
Contact  { id, name, pushName?, phone?, isGroup, ghostCount, mode?: Mode, vip: bool }
Rule     { id?, groupId: "", contactId: "", mode: "all"|"ghost"|"log"|"off", vip: bool }
Settings { defaultDmMode, defaultGroupMode, contactRulesApplyInGroups: bool,
           quietHours: {enabled, start:"HH:MM", end:"HH:MM", days:int[] (1=Pzt…7=Paz)},
           pausedUntil: ms|0, rateLimitPer10Min: int, notifyAudio: bool,
           timing: {expireAfterMs, sendGraceMs, minGhostTypingMs, lateMessageWindowMs},
           retentionDays: int, sound: bool, autostart: bool (yalnızca masaüstü), language: "tr"|"en" }
```

### 9.3 Olaylar (sunucu → istemci, JSON-RPC bildirimi, `id` yok)
| `method` | `params` |
|---|---|
| `status.changed` | `Status` |
| `pair.qr` | `{code: string}` (QR içeriği, her yenilemede yeniden) |
| `pair.code` | `{code: "ABCD-EFGH"}` |
| `pair.success` | `{me}` |
| `session.upsert` | `Session` (başladı/güncellendi/bitti/düzeltildi) |
| `notify.show` | `Notification` (yalnızca mobil EventSink'e) |
| `notify.dismiss` | `{key}` (yalnızca mobil) |
| `contacts.changed` | `{}` |

Hata kodları: `-32602` geçersiz param, `-32601` bilinmeyen yöntem, `1001` eşleşmemiş, `1002` zaten eşleşmiş, `1003` WhatsApp hatası.

### 9.4 v2.1 eklemeleri (Rehber ve Grup Nabzı)

`Contact` alanları netleştirildi: `name` = **yalnız rehberde kayıtlı ad** (FullName/FirstName/BusinessName), boşsa kayıtsız;
`pushName` = WhatsApp adı (anlamsızsa boş); `phone` = rakamlar; `isSaved` = name != "". Kendi hesabın (`status.me.jid`) hiçbir listede dönmez.
İsimsiz LID'ler (ne name ne pushName ne phone) rehber listelerinde dönmez.

| Yöntem | Params | Sonuç |
|---|---|---|
| `chats.list` | `{kind:"contact"\|"group", activeOnly?: bool (vars. true), query?, limit? (vars. 100), offset?}` | `{items: ChatSummary[], total}` son etkinliğe göre (etkinliksizler isme göre). Kişi sayaçları (`ChatSummary`, `stats.contact`) ve `activeOnly` ("yalnız yazanlar") filtresi **yalnız birebir (DM) oturumlarına dayanır**; grupta yazmalar yalnızca `groups.pulse` üye istatistiklerinde ve `chats.list{kind:"group"}` içinde görünür. |
| `groups.pulse` | `{groupId}` | `GroupPulse` |
| `chats.get` | `{id}` (kişi JID'i ya da grup JID'i) | `ChatSummary` — etkinliği olmasa da döner; bilinmeyen kişi için §B kuralıyla numaradan üretilir; geçersiz id → -32602 |

```ts
ChatSummary { id, isGroup, title, subtitle, savedName?, pushName?, phone?, isSaved, memberCount?,
              lastActivityAt?: ms, lastState?: string, lastSenderTitle?: string, lastTypedMs?: ms,
              ghost, sent, audio, total, mode?: Mode, vip }
GroupPulse  { group: ChatSummary, live: Session[], leaders: MemberStat[] (ilk 5, ghost>0),
              members: MemberStat[] (etkinliği olanlar önce), heatmap: int[7][24] (0=Pzt, yerel saat),
              busiest?: {day:int, hour:int} }
MemberStat  { id, title, subtitle, isSaved, ghost, sent, audio, total, lastActivityAt?, mode?: Mode /* participant kuralı */ }
```
`title`/`subtitle` DESIGN v2.1 §B kuralına göre **çekirdekte** üretilir (tek kaynak): kayıtlı → (ad, telefon);
kayıtsız+pushName → ("~ " + pushName, telefon + " · Rehberde kayıtlı değil"); kayıtsız → (telefon, "Rehberde kayıtlı değil");
LID → ("~ " + pushName | "Gizli numara", "Numara gizli"); grup → (ad, "{n} üye").
`Session` DTO'suna eklenir: `senderTitle`, `senderSubtitle`, `chatTitle` (aynı kural; eski `senderName`/`chatName` geriye uyum için kalır = title).
PushName kaynakları: whatsmeow ContactInfo.PushName, `events.PushName`, gelen mesajın `Info.PushName` — hepsi `contacts.push_name`'e yazılır (anlamsız değerler hariç).
Grup üye sayısı `GetJoinedGroups` katılımcı sayısından.

## 10. Bağlantı ve dayanıklılık

- Açılışta: cihaz kayıtlıysa `Connect()`, değilse `unpaired`.
- Eşleştirme: QR (`GetQRChannel`) ya da telefon kodu (`PairPhone`, mobilde varsayılan, telefon kendi ekranındaki QR'ı okuyamaz).
- `events.Connected` → `SendPresence(available)` + kişileri ve grupları senkronize et (`Store.Contacts.GetAllContacts`, `GetJoinedGroups`), `contacts.changed` yayınla.
- Her 10 dk'da bir `SendPresence(available)` yenilenir (sunucunun bizi çevrimdışı saymasını önler).
- `events.Disconnected` → whatsmeow kendi yeniden bağlanır (`EnableAutoReconnect=true`); 2 dk'dan uzun sürerse health bildirimi.
- `events.LoggedOut` → cihaz silinir, `logged_out`, health bildirimi.
- `events.StreamReplaced` → başka bir oturum devraldı, yeniden bağlanma yok, `disconnected` + lastError.
- Android: `CoreService` START_STICKY foreground service (`foregroundServiceType="specialUse"`), BOOT_COMPLETED ve MY_PACKAGE_REPLACED alıcıları, pil optimizasyonu muafiyeti isteği, ağ değişince `Reconnect`.
- Masaüstü: tek örnek kilidi (veri dizininde kilit dosyası), tray menüsü: "Göster", "1 saat duraklat"/"Devam et", "Çıkış".
  Arayüz açılırken daemon çalışmıyorsa arayüz onu başlatır (yanındaki `whowritesd` ikilisi).

## 11. Gizlilik ve güvenlik

- Hiçbir veri cihaz dışına gönderilmez; telemetri yok. Mesaj **içerikleri saklanmaz**, yalnızca yazma meta verisi.
- API yalnızca loopback + rastgele token. Token dosyası 0600.
- Log'larda telefon numaraları maskelenir (`9055*****12`).
- Arayüzde "Gizlilik rehberi": WhatsApp → Ayarlar → Gizlilik → Son görülme ve çevrimiçi → "Hiç kimse" + "Son görülme ile aynı".
- Resmi olmayan istemci olduğu, hesap riski taşıdığı ilk açılışta açıkça yazılır.

## 12. Sürüm ve araçlar

Go 1.27, whatsmeow (en güncel), modernc.org/sqlite, github.com/coder/websocket, fyne.io/systray, github.com/godbus/dbus/v5,
git.sr.ht/~jackmordaunt/go-toast/v2, golang.org/x/mobile (gomobile), github.com/oklog/ulid/v2.
Kotlin 2.4.21, Compose Multiplatform 1.12.2, AGP 9.5.3, Gradle 9.9.3, JDK toolchain 21, ktor-client 3.x (websockets), kotlinx-serialization 1.13.
Android minSdk 26, targetSdk/compileSdk 36. **cgo kullanılmaz** (Linux/Windows çapraz derleme için `CGO_ENABLED=0`).
