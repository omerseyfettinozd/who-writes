# Görev B — core/store

Yazacağın dizin: `core/store/`. ARCHITECTURE §8 ve §9 (sonuç şekilleri) birebir.

```go
package store
func RegisterDriver()                       // sync.Once; modernc sqlite sürücüsünü "sqlite3" adıyla kaydeder (whatsmeow bunu bekler)
func DSN(path string) string                // file:<path>?_pragma=foreign_keys(1)&_pragma=journal_mode(WAL)&_pragma=busy_timeout(5000)
func Open(ctx context.Context, path string) (*Store, error)   // RegisterDriver + göçler
func (s *Store) Close() error

// Oturumlar
func (s *Store) UpsertSession(ctx, model.Session) error
func (s *Store) GetSession(ctx, id string) (SessionRow, error)          // bulunamazsa ErrNotFound
type ListQuery struct{ Filter string; Query string; ChatID, SenderID string; Before time.Time; Limit int }
type SessionRow struct{ model.Session; ChatName, SenderName string }
func (s *Store) ListSessions(ctx, ListQuery) (items []SessionRow, nextBefore *time.Time, err error)
func (s *Store) DeleteSessions(ctx, ids []string, all bool) (int, error)
func (s *Store) CloseDanglingSessions(ctx, now time.Time) (int, error)  // açık kalanları unknown/disconnect yap
func (s *Store) Prune(ctx, olderThan time.Time) (int, error)

// İstatistik (loc: kullanıcının saat dilimi)
type Counts struct{ Total, Ghost, Sent, Audio int }
type Overview struct{ Today, Week Counts; TopGhosters []RankedContact }   // RankedContact{ID, Name string; Count int}, ilk 5, son 30 gün
func (s *Store) Overview(ctx, now time.Time, loc *time.Location) (Overview, error)
type ContactStats struct{ Total, Ghost, Sent, Audio, Blip int; AvgTypedMs, LongestTypedMs int64; HourHistogram [24]int; DayHistogram [7]int; LastSeenTypingAt *time.Time }
func (s *Store) ContactStats(ctx, id string, loc *time.Location) (ContactStats, error)   // id grup ise chat_id, değilse sender_id

// Kişiler
func (s *Store) UpsertContacts(ctx, []model.Contact) error
func (s *Store) GetContact(ctx, id string) (model.Contact, error)
type ContactQuery struct{ Query, Kind, Sort string; Limit, Offset int } // Kind: contact|group|all|ruled ; Sort: ghost|name|recent
func (s *Store) ListContacts(ctx, ContactQuery) ([]model.Contact, error)  // GhostCount, Mode, VIP doldurulmuş
func (s *Store) PutLIDMapping(ctx, lid, pn string) error
func (s *Store) ResolveLID(ctx, lid string) (pn string, ok bool, err error)

// Kurallar ve ayarlar
func (s *Store) ListRules(ctx) ([]model.Rule, error)
func (s *Store) SetRule(ctx, model.Rule) (model.Rule, error)   // (GroupID,ContactID) eşsiz upsert, ID yoksa ULID, mode doğrula
func (s *Store) DeleteRule(ctx, id string) error
func (s *Store) GetSettings(ctx) (model.Settings, error)        // kayıtlı yoksa DefaultSettings
func (s *Store) PatchSettings(ctx, patch json.RawMessage) (model.Settings, error)  // kısmi JSON birleştir, doğrula (modlar, HH:MM, aralıklar), kaydet
```
- Filtreler: all; live=state∈{composing,paused}; ghost=state=abandoned; sent=state=sent; audio=media∈{audio,mixed}; groups=is_group=1.
  Sıralama started_at DESC, Before (hariç) imleci, Limit varsayılan 50, en fazla 200; nextBefore = son öğenin started_at'ı (dolu sayfa ise) yoksa nil.
- İsim arama Türkçe duyarlı ve aksansız olmalı (ör. "sukru" → "Şükrü", "IŞIK" ↔ "ışık"): contacts tablosuna normalize edilmiş
  `search_name` sütunu ekle (Go tarafında katla), sorgu da aynı katlamayla. Bunu `docs/DECISIONS.md`'ye bir satır olarak yaz.
- ChatName/SenderName: contacts'tan; isim yoksa push_name, o da yoksa telefon (JID'in kullanıcı kısmı, "+90 5xx xxx xx xx" biçimi), LID ise "Bilinmeyen".
- Saat dağılımları Go tarafında `loc` ile hesaplanır (SQLite saat dilimi kullanma). DayHistogram index 0 = Pazartesi.
- Zamanlar Unix ms INTEGER. Tüm sorgular parametreli. Göçler `schema_version` ile ileri sürümlenebilir.
## Testler
Geçici dizinde gerçek SQLite: göç, upsert/list/filtre/arama (Türkçe), sayfalama imleci, istatistik ve saat dilimi,
kurallar eşsizliği, ayar yaması doğrulama hataları, LID eşleme, Prune, CloseDanglingSessions.
