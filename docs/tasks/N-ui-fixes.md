# Görev N — Arayüz düzeltme turu (cihazda yapılan buton testinden)

Yazacağın dizin: yalnızca `app/`. `core/`'a DOKUNMA (başka ajan aynı anda `chats.get` ekliyor; sözleşmesi `docs/ARCHITECTURE.md` §9.4 tablosunda).
Önce `docs/DESIGN.md` (özellikle "v2.1" bölümü A–H) ve mevcut `app/shared/src/commonMain` kodunu oku.

Düzelt (hepsi zorunlu):
1. **Özel kural silme onayı:** Ayarlar > Özel kurallar'da çöp kutusu doğrudan siliyor → `ConfirmActionDialog` ile onay ("Kuralı sil?", hedefin başlığı, İptal/Sil).
2. **Kişi sayfası kimliği:** Kişi sayfası Akış oturum sayfasından ("Bu kişinin geçmişi"), grup üyesinden ("Kişi sayfasına git") veya deep link'ten açılınca
   başlık çıplak numara oluyor, kopyala/WhatsApp butonları kayboluyor. Kişi/grup detayına her girişte `CoreApi.chatsGet(id)` (yeni: `chats.get {id}` → `ChatSummary`)
   ile kimliği yükle; liste kartından gelindiyse elindeki ChatSummary ile anında göster, sonra chatsGet ile tazele. İstemci tarafındaki kimlik kopyası (util/Identity.kt
   içindeki B kuralı yedeği) kaldırılabilir; tek kaynak çekirdek.
3. **"Bu kişi için kural" diyaloğu** yanlış ön seçim yapıyor (birebir kişide "Silme"). Ön seçim = mevcut kural modu; kural yoksa sohbet türüne göre
   `settings.defaultDmMode` / `defaultGroupMode` ve "Varsayılan kullanılıyor" notu. Tüm mod seçicilerinde aynı mantık tek bir yerde (RuleEditor) olsun.
4. **VIP/mode titremesi:** art arda iki değişiklikte eski yanıt yeni durumu ezebiliyor. RuleEditor'da istek sırası (sequence) tut, yalnız en son isteğin
   sonucunu uygula; iyimser güncelleme + hata olursa geri al. Uzun basma menüsü ve detay ekranı aynı kaynaktan (tek StateFlow) beslensin.
5. **Boş durum metinleri:** Akış'ta filtre ya da arama sonucu boşsa "Henüz kimse yazmadı" yerine "Sonuç yok" + "Filtreyi veya aramayı değiştir" (+ "Filtreyi temizle"
   metin butonu). Gerçekten hiç oturum yoksa mevcut metin kalsın.
6. **Akış uzun basma:** Sohbetler'deki hızlı menünün aynısı (4 mod + Varsayılana dön + VIP (kişide) + "Kaydı sil" onaylı). Dokunma = detay sayfası (mevcut).
7. **Geçmiş kartları:** kişi ve grup detayındaki oturum kartlarına dokununca Akış'taki "Oturum Detayı" alt sayfası açılsın (aynı bileşeni yeniden kullan).
   `SessionCard` içindeki boş `onClick = {}` kalmasın.
8. **Isı haritası:** gün etiketleri (Pt..Pz) yarıya kesiliyor → satır yüksekliği ≥ etiket yüksekliği; etiket sütunu sabit genişlik, dikey ortalı.
   Grup sayfasında liderlik tablosu yalnız ghost>0 üye varsa görünür; yoksa kartın yerinde tek satır "Bu grupta henüz yazıp silen yok" göster.
9. **Düzen/metin:**
   - "Varsayılana dön" belirince mod kartı zıplamasın (alanı her zaman ayır; yoksa görünmez/disabled).
   - Sessiz saatler kapalıyken saat butonları ve gün çipleri soluk (alpha 0.4) ve devre dışı.
   - Pil satırı tekrarı: tek satır = başlık "Pil optimizasyonu" + durum pill'i ("Kısıtlı"/"Serbest") + tek buton "Kapat" (serbestse buton yok).
   - "Üye kuralları: N" satırı diğer metinlerle aynı hizada, başında `Rule`/`Tune` ikonu.
   - Grup WhatsApp butonu yalnız WhatsApp'ı açabildiği için ikon açıklaması "WhatsApp'ı aç" olsun (sohbeti açıyormuş gibi davranmasın).
10. **Dışa aktarma:** Android'de ham metin diyaloğu yerine paylaşım sayfası: `PlatformHooks.shareText(fileName, mime, content)` ekle; Android'de
    `Intent.ACTION_SEND` (text/plain ya da text/csv, EXTRA_TEXT + EXTRA_SUBJECT = dosya adı), masaüstünde çekirdeğin döndürdüğü dosya yolunu göster +
    "Klasörü aç" butonu (`openUrl("file://…")` / Desktop.open). Diyalog metni kesilmesin.
11. **Sekme kaybı:** Sistem ekranından (pil, bildirim ayarı, WhatsApp) dönünce Ayarlar sekmesindeyken Akış'a dönüyor. Seçili sekmeyi ve gezinme durumunu
    süreç/aktivite yeniden oluşturulmasına dayanıklı tut (`rememberSaveable` / SavedStateHandle; NavController'ın kendi state'i ile). Ayarlar yine her
    ilk açılışta en üstten başlasın ama sistem ekranından dönüşte konum korunsun.
12. **Sürüm:** `androidApp` versionName "2.1.0", versionCode 2; masaüstü paket sürümü 2.1.0.
- Metinler tr + en; kaçışlı kesme işareti yok.
- Testler: RuleEditor sıra/yarış testi, ön seçim mantığı testi, Feed boş durum ayrımı testi.
## Doğrulama
`cd app && ./gradlew --console=plain :shared:desktopTest :desktopApp:compileKotlin :androidApp:assembleDebug` başarılı olmalı.
`chats.get` çekirdekte henüz yoksa bile derleme/test FakeCoreClient ile geçmeli.
