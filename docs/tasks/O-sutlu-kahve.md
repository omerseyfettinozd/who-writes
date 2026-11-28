# Görev O — "Sütlü Kahve" temasına tam geçiş

Yazacağın dizin: yalnızca `app/` (shared, androidApp, desktopApp). `core/`'a dokunma.
Önce oku: `docs/DESIGN.md` → **"v2.2 — Sütlü Kahve"** bölümü (K1–K3, GEÇERLİ), ardından v2.1 (A–H, ekran yapısı) ve
`docs/design/sutlu-kahve/NR-HANDOFF.md` §2–§3, `docs/design/sutlu-kahve/NR-Theme.kt`, `docs/design/sutlu-kahve/mockups/*.dc.html`
(HTML'leri metin olarak oku: inline stillerdeki renk, px, yazı tipi ve metinler birebir referanstır; Main=Akış, Detay=alt sayfa,
Sohbetler, SohbetDetay=kişi/grup detayı, Ayarlar, TasarimSistemi=bileşen kuralları).

Yapılacaklar:
1. `ui/theme/Theme.kt`: Dark Studio paletini **tamamen kaldır**; NR-Theme.kt'deki tüm sabitleri, `lightColorScheme`'i, avatar paletlerini ve tipografiyi
   aynı adlarla taşı. Fontlar `composeResources/font/` altında (fraunces_*, nunito_*) — `Font(Res.font.x, weight)` ile FontFamily kur.
   K2 tablosundaki Who Writes anlamsal renklerini `object WwColors` (veya benzeri) içinde tanımla; hiçbir ekranda sabit renk/eski Accent* kalmasın
   (`grep -rn "Accent\|BgMain\|BgSurface\|0xFF0B0F17" app/` boş dönmeli).
2. Tüm bileşenleri K1 kurallarına göre yeniden giydir (22dp kart, gölgesiz 1dp #EADCC8 çizgi, tam yuvarlak chip/buton, ≥44dp dokunma, liste satırları tek kartta
   ayırıcıyla, ikon yok-emoji yok, Fraunces başlıklar, Nunito gövde, bölüm etiketleri 12sp/800 BÜYÜK HARF #8A6A4C).
3. Ekranları K3'e göre uyarla: Akış (3'lü istatistik kartı + kişi/grup başına günde tek satır + NR Detay alt sayfası),
   Sohbetler (sayılı chip'ler, bölüm başlıkları, rozetler), Kişi/Grup detayı (balon kartlar, kesik çizgili tarçın "yazıp sildi" balonu, kilitli bilgi hapı,
   detayda alt gezinme gizli), Ayarlar (en üstte sağlık kartı + 2×2 durum hücresi, bölüm sırası, saklama segmenti 7/30/180/Süresiz).
   v2.1'deki tüm işlevler (mod seçimi, VIP, Grup Nabzı, duraklatma sayfası, uzun basma menüleri, onaylar, paylaşım, dışa aktarma) **korunmalı**.
4. Android: `MainActivity` sistem çubukları açık temaya (Süt zemin, koyu ikonlar: `SystemBarStyle.light`), pencere arka planı #F7F1E8;
   `styles.xml` tema renkleri; bildirim rengi kahve #6F4326; uygulama ikonu K3 son maddesine göre (krema zemin, kahve balon, 2 kahve + 1 tarçın nokta;
   adaptive + monochrome). Masaüstü: pencere/ikon aynı.
5. Metinler tr + en; emoji kullanılan arayüz metinlerini ikonlu metne çevir.
## Doğrulama
`cd app && ./gradlew --console=plain :shared:desktopTest :desktopApp:compileKotlin :androidApp:assembleDebug` başarılı olmalı.
Mevcut ViewModel testleri geçmeye devam etmeli. Raporunda her mockup için hangi composable'ın karşılık geldiğini listele.
