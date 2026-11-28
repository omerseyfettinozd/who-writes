# Görev P — Sütlü Kahve cila ve hata turu (cihaz QA bulguları)

Yazacağın dizin: yalnızca `app/` (shared, androidApp, desktopApp). `core/`'a dokunma.
Referans: `docs/DESIGN.md` "v2.2 — Sütlü Kahve" (K1–K3) ve `docs/design/sutlu-kahve/mockups/*.dc.html` (metin olarak oku; ölçüler oradan).
Her madde zorunludur. Kişisel veri içeren örnek metinleri koda/teste koyma; test verileri uydurma isimler olsun.

## İşlev hataları (önce bunlar)
F1. **Sohbetler sekmesi bazen tepki vermiyor:** Akış'ta alt sayfa/diyalog işlemlerinden sonra alt gezinmedeki Sohbetler'e dokunmak hiçbir şey yapmıyor
    (App.kt `navigateTopTab` içindeki saveState/restoreState/launchSingleTop mantığı; aynı rotaya tekrar gitme koşulu ya da açık kalan sheet state'i şüpheli).
    Sekme geçişini sağlamlaştır: sekme seçimi tek StateFlow'da, gezinme `popUpTo(startDestination){saveState=true}; launchSingleTop=true; restoreState=true`,
    sekmeye geçmeden önce açık alt sayfaları kapat. Bunu ViewModel/gezinme testiyle kapsa.
F2. **Sustur / Susturmayı kaldır:** "Bu kişiyi sustur" mevcut kuralı (mod+VIP) ezip `log` yapıyor; "Susturmayı kaldır" kuralı tamamen siliyor ve önceki modu kaybediyor.
    Doğrusu: susturmadan önceki kural durumunu (yoksa "kural yok") RuleEditor'da hatırla ve kaldırınca aynen geri yükle; uygulama yeniden başlasa da bilgi kaybolmasın diye
    önceki durumu kuralın yanında saklamak gerekirse `settings` içinde `mutedPrevious: {"<group>|<contact>": {"mode":..,"vip":..}|null}` anahtarı kullan
    (settings.set kısmi JSON destekliyor; bilinmeyen anahtarları çekirdek yok sayabilir — öyleyse istemci tarafında `PlatformHooks` üzerinden basit bir kalıcı
    anahtar-değer deposu ekle: Android SharedPreferences, masaüstü `~/.config/who-writes/ui.json`).
F3. **VIP aç-kapa artık kural bırakmasın:** kural yokken VIP açılırsa varsayılan modla kural oluşur; VIP kapatılınca ve mod varsayılana eşitse kural silinsin.
F4. **JSON dışa aktarma hiçbir şey yapmıyor** (CSV çalışıyor) — büyük içerik `Intent.EXTRA_TEXT` sınırını aşıyor. Android'de içeriği `cacheDir/exports/<ad>.json|csv` dosyasına yaz,
    `FileProvider` (authority `io.whowrites.app.exports`, manifest + `res/xml/file_paths.xml`) ile `ACTION_SEND` + `EXTRA_STREAM`, `FLAG_GRANT_READ_URI_PERMISSION`;
    hata olursa kullanıcıya snackbar göster. Her iki biçim de aynı yoldan.
F5. **"Bağlantıyı yenile"** dokununca görünür geri bildirim yok → snackbar "Yeniden bağlanılıyor…" ve durum hapı geçişi; adı "Yeniden bağlan".
F6. **Grup alt sayfasında "Kopyala"** grup adını kopyalıyor ama numara kopyalıyormuş gibi etiketli → grupta "Adı kopyala", kişide "Numarayı kopyala"; numara yoksa gizle.

## Görsel / metin
V1. **Kesilen grup/kişi adları:** başlık kendi satırında `weight(1f)`, `maxLines = 2`, saat sağda sabit yuva; durum pill'leri ve rozetler ikinci satıra.
    Gruplar sekmesinde ve grup avatarı zaten grup ikonu taşıdığında ayrıca "grup" pill'i gösterme. Detay başlıklarında 2 satıra izin ver (Fraunces 20sp).
V2. **Saat hizası:** tüm liste satırlarında saat `Alignment.TopEnd`'te sabit genişlikli yuvada (`widthIn(min=44.dp)`, sağ iç boşluk 14dp), pill sayısından bağımsız.
V3. **Sohbetler ikinci satırı sıkışık:** rozetler başlık satırının sağına ya da üçüncü satıra; alt satır en az 1 tam satır; numara kesilmesin.
V4. **Sohbet sayaçları** ("Kişiler 5", "Gruplar 1") "Yalnız yazanlar" filtresine uysun (filtre değişince yeniden say).
V5. **Akış çipleri:** "Yazıp sildi" (küçük s); K3'teki "Gruplar" çipi eklensin; "Canlı" yalnız canlı oturum varken.
V6. **Kaçışlı kesme işareti:** `WhatsApp\'ta aç` görünüyor → Compose Resources string'lerinde ters eğik çizgi kalmasın (tümünü tara: `grep -rn "\\\\'" app/shared/src`).
    3'lü kare buton etiketleri 2 satıra sığsın (13sp, `maxLines=2`, ortalı).
V7. **Detay alt sayfası:** hata ayıklama satırı ("18:15:11 → 18:15:26 · 2 sinyal · —") kaldırılsın; oturum satırında "18:15 · 15 sn" yeterli; boş neden için "—" yazılmasın.
    Uzun listede oturum kutusu ekranın en fazla %40'ı (iç kaydırma), ana butonlar hep görünür; alt kenar `navigationBarsPadding` + 24dp.
    Detay sayfasından açıldığında "Tüm geçmişi aç" gizlensin. Silme diyaloğu başlığı "Kayıtları sil".
V8. **Mod etiketleri her yerde aynı:** Hepsi · Silme · Sessiz · Kapalı (uzun basma menüsü dahil); menü dokunulan satırın sağ ucuna/ dokunma noktasına bağlansın;
    kural diyaloğundaki büyük boşluk 8dp'ye insin.
V9. **U+2011 vb. tire/boşluk karakterleri:** gösterimden önce adları normalize et (U+2011, U+2010, U+00AD → "-", U+00A0 → " "), fontta eksik glif kalmasın.
V10. **Üyeler listesi:** satırlar ayrı kırık kartlar değil, tek 22dp kart içinde ayırıcılı (ayırıcı 70dp içeriden); üye sayısı başlıkla tutarlı ("1000 üye" ile "Üyeler (999)" çelişmesin:
    kendin hariçse açıkla ya da aynı sayıyı göster). "Tüm üyeler" ≥44dp gerçek metin butonu; mod kartında başlık-açıklama arası 8dp, kart iç boşluğu 16dp.
V11. **Geçmiş balonları:** grupta gönderen adı avatar paletinin metin rengiyle; balon genişliği tutarlı (`fillMaxWidth(0.86f)`); liste altına 72dp boşluk (kilitli bilgi hapı içeriği örtmesin).
V12. **Kişi detayı başlığı:** "Rehberde kayıtlı değil" başlıktan çıkıp adın altında küçük bir pill olsun; numara tam görünsün. Histogramda 0/6/12/18/23 etiketleri.
V13. **Ayarlar metinleri:** sağlık hücresi "Otomatik başlatma" (2 satırlı hücre, kısaltma yok); "VIP kişiler sessiz saatlerde de bildirim alır." soluk renkte (#6E5A4A);
    ondalıklar Türkçe virgülle ("1,5 sn"); ipucu kartı normal kart kenarıyla (tarçın yalnız hata için); tırnaklar “ ”; sürüm satırı normal metin.
V14. **VERİ kartı:** "Bildirim sesi" BİLDİRİM KURALLARI'na taşınsın; tekrarlanan başlıklar kaldırılsın ("Dışa aktar" altında JSON · CSV iki tam genişlik buton;
    "Test bildirimi" altında "Yazıyor" · "Yazıp sildi"); sistem ayarı açan satırların hepsi aynı `OpenInNew` ikonu.
## Doğrulama
`cd app && ./gradlew --console=plain :shared:desktopTest :desktopApp:compileKotlin :desktopApp:test :androidApp:assembleDebug :androidApp:lintDebug` başarılı olmalı.
F1–F3 için birim testi yaz. Raporda her maddeyi (F1–F6, V1–V14) tek satırla nasıl çözdüğünü yaz.
