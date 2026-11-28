# Görev Q — Kişiler yalnız birebir (DM) yazanlar

Kullanıcı kararı: **Sohbetler > Kişiler** sekmesinde yalnızca sana birebir yazan (DM) kişiler listelenir; gruplarda yazmak bir kişiyi Kişiler'e sokmaz.
Gruptaki yazmalar yalnız Gruplar ve Grup Nabzı'nda (üye istatistikleri) görünür.

Yönetici şu kod değişikliklerini zaten yaptı (bunları koru, geri alma):
- `core/store/chats.go` `chatAggregates`: kişi toplaması koşulu `is_group = 0` (önceden `1=1`).
- `core/store/stats.go` `ContactStats`: kişi için `sender_id = ? AND is_group = 0`.
- `app/.../viewmodel/ContactDetailViewModel.kt`: kişi geçmişi `sessionsList(chatId = contactId)` ve canlı güncelleme yalnız `!isGroup && chatId == contactId`.

Senin işin (yalnız `core/` testleri + gerekli küçük düzeltmeler, `app/` testleri, `docs/ARCHITECTURE.md` §9.4 metni, `docs/DECISIONS.md`):
1. `scripts/check-go.sh ./...` şu anda bu testlerde kırık: `core/service` TestChatsListService, TestChatsGetService; `core/store` TestListChatsContactsActiveAndAll, TestListChatsFieldsAndTitles
   (ve varsa diğerleri). Test verisini ve beklentileri yeni kurala göre güncelle; yeni kuralı açıkça doğrulayan test ekle:
   yalnız grupta yazmış kişi `chats.list{kind:"contact", activeOnly:true}`'da YOK, DM'de yazan VAR; kişinin sayaçları yalnız DM oturumları; `chats.get` kişi sayaçları DM;
   `groups.pulse` üye istatistikleri değişmeden grup oturumlarını sayar; `stats.contact` kişi için DM.
   Ürün kodunda tutarsızlık bulursan (ör. `lastActivityAt`, `lastState` hâlâ grup oturumundan geliyorsa) düzelt.
2. `docs/ARCHITECTURE.md` §9.4'te "Counters for a contact cover every session where they were the sender, groups included" anlamındaki kuralı
   "kişi sayaçları ve 'yalnız yazanlar' yalnız birebir (DM) oturumlarına dayanır" olarak güncelle; `docs/DECISIONS.md`'ye tarihli bir satır ekle.
3. `app/` tarafında `ContactDetailViewModelTest` vb. `senderId` bekleyen testleri `chatId` ile güncelle; kişi sayfasında hiç DM yoksa boş durum metni
   "Sana birebir yazmadı" olsun (tr/en string ekle), grup üyesinden açılmışsa altında "Grup etkinliği için grup sayfasına bak" notu yeterli.
## Doğrulama
`scripts/check-go.sh ./...` → `SONUC: TEMIZ` ve `cd app && ./gradlew --console=plain :shared:desktopTest :androidApp:assembleDebug` başarılı.
