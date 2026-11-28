# Görev M — core: `chats.get`

Yazacağın dizin: yalnızca `core/` (store, service, api ve testleri). `app/` dizinine DOKUNMA (başka ajan çalışıyor).
Sözleşme: `docs/ARCHITECTURE.md` §9.4 tablosundaki yeni `chats.get` satırı.
- `chats.get {id}` → tek bir `ChatSummary`. Mevcut `store.ListChats` toplama mantığını yeniden kullan (aynı alanlar: title/subtitle,
  savedName, pushName, phone, isSaved, memberCount, lastActivityAt, lastState, lastSenderTitle, ghost/sent/audio/total, mode, vip).
- id kişi PN JID'i, LID ya da grup JID'i olabilir. Hiç oturumu/kişi kaydı yoksa: id'den §B kuralıyla (model.Describe) üretilen özet, sayaçlar 0.
- Kendi hesabın id'si istenirse yine özet döndür (listelerde gizlemek ayrı konu). Geçersiz/boş id → -32602.
- Testler: kayıtlı kişi, kayıtsız+pushName, hiç bilinmeyen numara, grup, geçersiz id. `scripts/check-go.sh ./...` → `SONUC: TEMIZ`.
