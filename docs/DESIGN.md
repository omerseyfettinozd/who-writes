# Who Writes v2 — Tasarım Spesifikasyonu

> Tasarım dili: **Dark Studio** (Notification Recorder ile birebir aynı). Tek tema: koyu.
> Bu belge arayüzün sözleşmesidir. Burada olmayan bir görsel karar gerekiyorsa en yakın mevcut kalıbı kullan ve `docs/DECISIONS.md`'ye yaz.

## 1. Tasarım belirteçleri (tokens)

`app/shared/src/commonMain/kotlin/.../ui/theme/Theme.kt` içinde **aynı adlarla** tanımlanır:

### 1.1 Renkler
| Belirteç | Hex | Kullanım |
|---|---|---|
| `BgMain` | `#0B0F17` | Ekran arka planı |
| `BgSurface` | `#131926` | Kartlar, alt gezinme, ray |
| `BgSurfaceAlt` | `#1B2438` | Avatar zemini, ikon kutuları, istatistik kutuları |
| `BgInput` | `#0F1522` | Arama ve metin alanları |
| `StrokeSubtle` | `#2A3750` | 1dp kenarlıklar, ayırıcılar |
| `TextPrimary` | `#EEF3FA` | Ana metin |
| `TextMuted` | `#8897B0` | İkincil metin, zaman, etiket |
| `AccentCyan` | `#2DD4BF` | Marka vurgusu, seçili çip, canlı "yazıyor" |
| `AccentBlue` | `#0EA5E9` | Birincil buton, gezinme göstergesi |
| `AccentGreen` | `#4ADE80` | Gönderdi, bağlı/dinliyor |
| `AccentRed` | `#F87171` | Yazıp sildi, hata, çıkış |
| `AccentAmber` | `#FBBF24` | Grup, uyarı, duraklatıldı, bağlanıyor |
| `AccentPurple` | `#A78BFA` | Sesli kayıt |

Material3 `darkColorScheme`: primary=AccentBlue, onPrimary=White, secondary=AccentCyan, onSecondary=BgMain,
tertiary=AccentAmber, background=BgMain, onBackground=TextPrimary, surface=BgSurface, onSurface=TextPrimary,
surfaceVariant=BgSurfaceAlt, onSurfaceVariant=TextMuted, outline=StrokeSubtle, error=AccentRed, onError=White.

### 1.2 Anlamsal renk eşlemesi (oturum durumu)
| Durum | Renk | Etiket | İkon (Material Icons Rounded) |
|---|---|---|---|
| composing / paused (canlı) | AccentCyan | "Yazıyor…" (animasyonlu 3 nokta) | `Edit` |
| abandoned | AccentRed | "Yazıp sildi" | `Backspace` |
| abandoned + audio | AccentPurple | "Ses kaydı · vazgeçti" | `MicOff` |
| sent | AccentGreen | "Gönderdi" | `Send` |
| sent + audio | AccentGreen | "Sesli gönderdi" | `Mic` |
| blip | TextMuted | "Kısa dokunuş" | `TouchApp` |
| unknown | TextMuted | "Bilinmiyor" | `HelpOutline` |
| grup etiketi | AccentAmber | grup adı | `Groups` |

### 1.3 Tipografi (sp)
| Stil | Boyut | Ağırlık | Satır | Renk |
|---|---|---|---|---|
| `headlineSmall` (ekran başlığı) | 21 | Bold | — | TextPrimary |
| `titleMedium` (kart başlığı, isim) | 16 | SemiBold | — | TextPrimary |
| `bodyMedium` | 14 | Normal | 20 | TextPrimary |
| `bodySmall` (alt satır, zaman) | 12 | Normal | 17 | TextMuted |
| `labelSmall` (pill, bölüm başlığı) | 11 | Medium | — | TextMuted |
| `statValue` (istatistik rakamı) | 22 | Bold | — | duruma göre |
| `pairCode` (eşleştirme kodu) | 30 | Bold, Monospace, harf aralığı 4sp | — | TextPrimary |

Yazı tipi: platform varsayılanı (Android Roboto, masaüstü Compose varsayılanı). `titleLarge` de 21sp Bold olarak tanımlanır (NR ile uyum).

### 1.4 Şekil, boşluk, kenarlık
| Öğe | Değer |
|---|---|
| Kart köşe | 14dp, kenarlık 1dp StrokeSubtle, zemin BgSurface, iç boşluk 16dp |
| Arama / metin alanı | 12dp köşe, zemin BgInput, kenarlık StrokeSubtle (odakta AccentCyan 0.6) |
| Filtre çipi | 10dp köşe; normal: zemin BgSurface + kenarlık StrokeSubtle + metin TextPrimary; seçili: zemin AccentCyan 0.20 + kenarlık AccentCyan 0.6 + metin AccentCyan |
| StatusPill | 8dp köşe, zemin renk 0.14, kenarlık renk 0.45, iç 8×3dp, 6dp nokta, 11sp SemiBold |
| Rozet (kart içi sayaç, örn. "3 sinyal") | 9dp köşe, zemin AccentPurple 0.14, kenarlık AccentPurple 0.45 |
| Buton | 9dp köşe, birincil zemin AccentBlue; tehlikeli: AccentRed; ikincil: kenarlıklı BgSurface |
| Avatar | 40dp daire (listede), 64dp (detay); zemin BgSurfaceAlt; baş harfler 15sp Bold; harf rengi isim hash'ine göre [Cyan, Blue, Green, Amber, Purple] |
| Gezinme göstergesi | AccentBlue 0.22, seçili ikon/metin AccentCyan, seçili olmayan TextMuted |
| Boşluk ölçeği | 4, 6, 8, 10, 12, 16, 20, 24, 32dp |
| Ekran kenar boşluğu | mobil 16dp, masaüstü 24dp |
| Kartlar arası | 10dp |
| İkon boyutu | 18dp satır içi, 22dp gezinme, 30dp boş durum |

### 1.5 Hareket
- Canlı "yazıyor" noktaları: 3 nokta, 6dp, sırayla 0.3→1.0 opaklık, döngü 900ms, 150ms kaydırma.
- Canlı kart kenarlığı: AccentCyan 0.35↔0.7 nabız, 1200ms.
- Liste ekleme: `animateItem()` (fade + kayma 200ms).
- Ekran geçişi: 180ms fade. Abartılı animasyon yok.

## 2. Yerleşim

- **Kompakt (< 600dp genişlik, Android telefon):** alt `NavigationBar` (zemin BgSurface), 4 sekme.
- **Orta/geniş (≥ 600dp, masaüstü ve tablet):** solda `NavigationRail` (zemin BgSurface, 80dp, üstte uygulama logosu),
  ≥ 1000dp'de Akış ve Kişiler **iki panelli** (liste 420dp + detay geri kalan).
- Masaüstü pencere: varsayılan 1180×760, en küçük 900×600, başlık "Who Writes".

Sekmeler (sıra sabit):
| # | Ad | İkon (Rounded) |
|---|---|---|
| 1 | Akış | `Notifications` |
| 2 | Kişiler | `People` |
| 3 | Kurallar | `Tune` |
| 4 | Ayarlar | `Settings` |

Eşleşmemişken (`unpaired`/`logged_out`) gezinme gizlenir, **Eşleştirme** akışı tam ekran gösterilir.

## 3. Ekranlar

### 3.1 Akış (Feed)
- **Başlık satırı:** sol "Yazma Akışı" (headlineSmall); altında bodySmall özet
  `Bugün 12 · Yazıp silen 4 · Gönderen 8`. Sağda bağlantı StatusPill:
  - connected → AccentGreen "Dinliyor"
  - connecting/pairing → AccentAmber "Bağlanıyor"
  - disconnected → AccentRed "Bağlantı yok"
  - `pausedUntil` gelecekte → AccentAmber "Duraklatıldı · 42 dk" (dokununca devam ettirme diyaloğu)
- **Arama:** "Kişi veya grup ara…" (Search ikonu), 300ms debounce, `sessions.list.query`.
- **Filtre çipleri (yatay kaydırılır):** Tümü · Canlı · Yazıp Sildi · Gönderdi · Sesli · Gruplar.
  "Canlı" seçiliyken yalnızca açık oturumlar.
- **Canlı şerit:** açık oturum varsa listenin üstünde, yatay kaydırılan küçük kartlar (avatar + isim + noktalar), AccentCyan nabızlı kenarlık.
- **Gün başlıkları:** labelSmall büyük harf, "BUGÜN", "DÜN", "25 KASIM", yapışkan (sticky).
- **Oturum kartı (SessionCard):**
  ```
  [Avatar 40]  Mehmet                    21:42
               [● Yazıp sildi]  14 sn yazdı · 3 sinyal
  ```
  Grup: isim satırı "Ahmet" + altında amber `Groups` ikonu ile "Aile Grubu" (bodySmall, AccentAmber).
  Canlı oturumda sağ üstte zaman yerine animasyonlu noktalar, durum pill'i AccentCyan "Yazıyor…", süre canlı sayar (1 sn tik).
  Dokununca: Oturum detay alt sayfası (mobil `ModalBottomSheet`, masaüstü sağ panel): başlangıç, bitiş, süre, sinyal sayısı,
  durum ve neden ("Durdu, mesaj gelmedi" / "25 sn sinyal yok" / "Bağlantı koptu"), "Bu kişinin geçmişi" butonu,
  "Bu kişi için kural" kısayolu, "Kaydı sil".
  Uzun basma / sağ tık: "Kişiye kural koy", "Sil".
- **Sayfalama:** `before` imleciyle sonsuz kaydırma, 50'şer.
- **Boş durum:** ikon `Visibility`, "Henüz kimse yazmadı", "Biri sana yazmaya başladığında burada göreceksin."
- **Hata durumu:** kart, AccentRed kenarlık, "Çekirdeğe bağlanılamadı" + "Tekrar dene".

### 3.2 Kişiler
- Başlık "Kişiler" + alt satır "142 kişi · 18 grup".
- Arama + segment çipleri: Kişiler · Gruplar · Kurallı (yalnızca kuralı olanlar).
- Sıralama menüsü (sağ üst `Sort` ikonu): En çok yazıp silen · İsim · Son yazma.
- **Satır:** Avatar 40 · İsim (titleMedium) · alt satır "12 kez yazıp sildi · son: dün 23:10" · sağda mod pill'i:
  `all` → AccentCyan "Her şey", `ghost` → AccentRed "Sadece silme", `log` → TextMuted "Sessiz kayıt",
  `off` → StrokeSubtle zeminli "Kapalı"; kuralsızsa pill yok (varsayılan geçerli). VIP ise isim yanında AccentAmber `Star` 14dp.
- **Kişi/Grup detayı:**
  - Üst: Avatar 64, isim, telefon (maskesiz, yalnızca yerel), grupsa katılımcı sayısı.
  - **İstatistik kutuları (2×2 ızgara, BgSurfaceAlt, 12dp köşe):** Yazıp sildi (AccentRed) · Gönderdi (AccentGreen) · Ort. yazma süresi · En uzun yazma.
  - **Saat dağılımı:** 24 sütunlu çubuk grafik (Canvas), sütun AccentCyan, en yüksek sütun AccentBlue, x ekseni 0/6/12/18, yükseklik 96dp.
  - **Kural kartı:** "Bildirim modu" segmentli seçici (4 seçenek: Her şey / Sadece silme / Sessiz kayıt / Kapalı) +
    "Varsayılanı kullan" bağlantısı + "VIP (sessiz saatlerde de bildir)" anahtarı.
    Grupta ek: "Katılımcı kuralları" listesi (katılımcı başına mod), "Katılımcı ekle" → `groups.participants` seçici.
  - Bu kişinin oturum listesi (SessionCard, sayfalı).

### 3.3 Kurallar
Kartlar halinde, her kart başlıklı (titleMedium) ve açıklamalı (bodySmall):
1. **Varsayılan modlar:** "Birebir sohbetler" segment (vars. Her şey), "Gruplar" segment (vars. Sadece silme),
   "Kişi kuralları gruplarda da geçerli" anahtarı.
2. **Sessiz saatler:** anahtar, başlangıç/bitiş saat seçici (mobil TimePicker diyaloğu, masaüstü aynı Compose diyaloğu),
   gün çipleri Pt Sa Ça Pe Cu Ct Pz. Alt not: "VIP kişiler sessiz saatleri deler."
3. **Duraklat:** butonlar 30 dk · 1 saat · 8 saat · Yarına kadar; duraklatılmışsa "Devam et" (AccentGreen).
4. **Hız sınırı:** kaydırıcı 1–20, "Bir kişiden 10 dakikada en fazla 6 bildirim".
5. **Sesli kayıt bildirimleri:** anahtar.
6. **Algılama hassasiyeti (gelişmiş, katlanır):** Vazgeçme süresi (10–60 sn, vars. 25), Gönderme toleransı (2–15 sn, vars. 6),
   En kısa yazma (0.5–5 sn, vars. 1.5), Geç mesaj düzeltmesi (5–60 sn, vars. 20). "Varsayılana dön" metin butonu.
7. **Kural listesi:** tüm özel kurallar (kişi/grup/katılımcı), satırda hedef + mod pill'i + sil ikonu. Boşsa "Özel kural yok".

### 3.4 Ayarlar
1. **Bağlantı kartı:** durum pill'i, bağlı hesap adı ve maskeli numara, "Bağlı cihaz olarak çalışıyor" açıklaması,
   "Çıkış yap" (AccentRed kenarlıklı, onay diyaloğu: "Bu cihazın WhatsApp bağlantısı kaldırılacak").
2. **Gizlilik rehberi kartı (AccentAmber kenarlık 0.5):** başlık "Çevrimiçi görünmemek için", 3 numaralı adım
   (WhatsApp → Ayarlar → Gizlilik → Son görülme ve çevrimiçi → "Hiç kimse" → Çevrimiçi: "Son görülme ile aynı").
3. **Bildirimler:** Ses anahtarı, "Deneme bildirimi gönder" (typing ve ghost), Android'de "Bildirim kanallarını aç".
4. **Arka plan:** Android: "Pil optimizasyonunu kapat" (durumu yeşil/kırmızı pill ile), "Otomatik başlatma" (üretici ayarına yönlendirme).
   Masaüstü: "Bilgisayar açılınca başlat" anahtarı (`settings.autostart`), "Arka plan servisi: çalışıyor (PID 1234)".
5. **Veri:** Tutma süresi (30/90/180/365 gün, Sınırsız), "Dışa aktar (JSON / CSV)", "Tüm geçmişi sil" (AccentRed, onay).
6. **Hakkında:** sürüm, çekirdek sürümü, "Resmi WhatsApp uygulaması değildir" uyarısı, GitHub bağlantısı.

### 3.5 Eşleştirme (Onboarding)
Tam ekran, ortalanmış en fazla 480dp sütun.
1. **Hoş geldin:** uygulama logosu (64dp, AccentCyan kalem + konuşma balonu), "Who Writes", "Sana kim yazıyor, kim yazıp siliyor, anında öğren."
   Uyarı kartı (AccentAmber): resmi olmayan istemci, hesap riski, verilerin cihazda kaldığı. Buton "Başlayalım".
2. **Yöntem seçimi:** iki büyük kart: "QR kod ile" (masaüstünde önerilen, `QrCode2` ikonu) · "Telefon numarası ile" (Android'de önerilen, `Dialpad`).
3. **QR:** 260dp beyaz zeminli QR (Compose ile çizilir, harici görsel yok), altında adımlar:
   "WhatsApp → Bağlı cihazlar → Cihaz bağla → QR'ı okut". QR her yenilendiğinde yumuşak geçiş. Yükleniyor: skeleton.
4. **Kod:** ülke kodu + numara alanı (placeholder "905xxxxxxxxx"), "Kod al" → büyük `pairCode` "ABCD-EFGH",
   "Kopyala" butonu, adımlar: "WhatsApp bildirimi açılacak → Telefon numarasıyla bağlan → kodu gir".
5. **Başarılı:** AccentGreen `CheckCircle` 64dp, "Bağlandı! Kişilerin yükleniyor…", ardından gizlilik rehberi ve
   (Android) bildirim izni + pil optimizasyonu adımları, sonra Akış.

## 4. Bildirimler (OS)

| Tür | Başlık | Gövde | Android kanal | Öncelik |
|---|---|---|---|---|
| typing | "✍️ Mehmet yazıyor…" / "✍️ Ahmet · Aile Grubu" | "Şu an sana yazıyor" / grup: "Grupta yazıyor" | `typing` (HIGH, kısa titreşim) | yüksek |
| typing audio | "🎙️ Mehmet ses kaydediyor…" | — | `typing` | yüksek |
| ghost | "👀 Mehmet yazdı ama göndermedi" | "14 sn yazdı · 21:42" | `ghost` (HIGH, varsayılan ses) | yüksek |
| ghost audio | "🎙️ Mehmet ses kaydetti ama göndermedi" | "8 sn kayıt · 21:42" | `ghost` | yüksek |
| health | "Who Writes bağlantısı koptu" | "Yeniden bağlanmaya çalışılıyor" / "Yeniden eşleştirmen gerekiyor" | `health` (DEFAULT) | normal |
| servis (Android FGS) | "Who Writes dinliyor" | "Bugün 12 · Yazıp silen 4" | `service` (MIN, sessiz) | düşük |

Android bildirim küçük ikonu: tek renkli kalem vektörü; renk AccentCyan. Dokunma: uygulamada ilgili kişinin detayını açar (deep link `whowrites://contact/<id>`).
Bildirim eylem butonları (yalnızca Android): typing ve ghost için "WhatsApp'ı aç" (com.whatsapp / com.whatsapp.w4b başlatır)
ve "Bu kişiyi sustur" (`rules.set{contactId, mode:"log"}` — grupta `groupId` ile birlikte; geri alma Kişiler ekranından).

## 5. Erişilebilirlik ve metin

- Tüm ikon butonlarında `contentDescription`.
- En küçük dokunma alanı 48dp (mobil), masaüstünde hover durumu: zemin BgSurfaceAlt.
- Metinler `strings` kaynağında (Compose Resources), dil: Türkçe (varsayılan) + İngilizce.
- Kontrast: TextMuted/BgSurface ≥ 4.5:1 sağlanıyor (NR'de doğrulanmış palet).
- Masaüstü klavye: Ctrl+F arama, Ctrl+1..4 sekmeler, Esc detayı kapatır.

## 6. Uygulama ikonu

Yuvarlatılmış kare (22% köşe), zemin `#0B0F17`→`#131926` dikey degrade, ortada AccentCyan konuşma balonu,
içinde üç nokta (sol iki AccentCyan, sağdaki AccentRed — "yazıp sildi" imi). SVG kaynak `app/shared/src/commonMain/composeResources/drawable/logo.xml`;
Android adaptive icon, Linux 256 PNG, Windows .ico (16–256) üretilir.

---

# v2.1 — Sade gezinme, Rehber ve Grup Nabzı (2026-11-28)

> Bu bölüm önceki §2–§3.4 ile çelişirse **bu bölüm geçerlidir.** Tasarım dili (renkler, tipografi, şekiller) aynı kalır.
> İlke: kullanıcı en fazla **2 dokunuşla** her şeye ulaşır; anlamsız veri (0 sayaçlar, "." isimler, kendi numarası) asla gösterilmez.

## A. Gezinme: 3 sekme
| # | Ad | İkon | İçerik |
|---|---|---|---|
| 1 | Akış | `Notifications` | Canlı + geçmiş yazma oturumları (mevcut, iyileştirildi) |
| 2 | Sohbetler | `Forum` | Rehber: Kişiler · Gruplar (NR "Sohbet Geçmişi" kalıbı) |
| 3 | Ayarlar | `Settings` | Bildirim kuralları + bağlantı + gizlilik + veri + hakkında |

"Kurallar" sekmesi kaldırıldı; içeriği Ayarlar'daki **"Bildirim kuralları"** kartına taşındı (en üstte).
Duraklatma hızlı erişim: Akış başlığındaki durum pill'ine dokununca alt sayfa: "30 dk · 1 saat · 8 saat · Yarına kadar · Devam et".

## B. Kimlik gösterimi (her ekranda aynı kural)
| Durum | Başlık satırı | Alt satır |
|---|---|---|
| Rehberde kayıtlı | `savedName` | `+90 5xx xxx xx xx` (bodySmall, TextMuted) |
| Kayıtsız, WhatsApp adı var | `~ pushName` (başta "~", TextPrimary) | `+90 5xx … · Rehberde kayıtlı değil` + küçük AccentAmber `PersonOff` ikonu |
| Kayıtsız, ad yok | `+90 5xx xxx xx xx` | `Rehberde kayıtlı değil` |
| Yalnız LID (numara çözülemedi) | `~ pushName` ya da "Gizli numara" | `Numara gizli (LID)` |
| Grup | grup adı | `{n} üye` |

- pushName boşluk/nokta/tek noktalama ise ("." "..", "-", emoji olmayan 1 karakter) **yok sayılır**.
- Avatar baş harfi: ilk harf/rakam olan karakter; yoksa `PersonOutline` ikonu. Emoji ise emojinin kendisi.
- Telefon her zaman uluslararası biçimde, gruplanmış.

## C. Sohbetler (Rehber) ekranı
- Başlık "Sohbetler", alt satır "12 kişi · 3 grup yazdı".
- Arama alanı (tüm rehberde arar: isim, WhatsApp adı, numara; Türkçe duyarsız).
- Segment çipleri: **Kişiler · Gruplar**. Sağda küçük anahtar: **"Yalnız yazanlar"** (varsayılan AÇIK).
  Açıkken yalnızca en az bir yazma oturumu olan sohbetler; kapalıyken tüm rehber (kayıtlı + WhatsApp adı olanlar; isimsiz LID'ler ve kendi numaran asla).
- Sıralama: son etkinlik (yeni üstte). Etkinliği olmayanlar isme göre.
- **Sohbet kartı (NR kalıbı, 14dp kart):**
  ```
  [Avatar 44]  Çivii                          14:25
               Son: Yazıp sildi · 5 sn                    (durum rengi)
               2 yazıp sildi · 1 gönderdi · 1 sesli  [ModePill]
  ```
  Meta satırı renkli sayaçlar: yazıp sildi AccentRed, gönderdi AccentGreen, sesli AccentPurple; sıfır olan sayaç gösterilmez.
  Hiç etkinlik yoksa ikinci satır = kimlik alt satırı (B tablosu), üçüncü satır yok.
  Grup kartında avatar AccentAmber zeminli `Groups` ikonu, ikinci satır "Son: ~Ahmet yazıp sildi".
- Uzun basma: hızlı mod menüsü (Her şey / Sadece silme / Sessiz kayıt / Kapalı / VIP aç-kapa).

## D. Kişi detayı (NR sohbet detayı kalıbı)
- **Üst çubuk** (BgSurface, alt kenarlık): ← geri · Avatar 40 · başlık + alt satır (B tablosu) · sağda `ContentCopy` (numarayı kopyala) ve `Chat` (WhatsApp'ta aç: `https://wa.me/<numara>`; numara yoksa gizli).
- **Bildirim modu kartı (en üstte, en önemli eylem):** 4'lü segment — etiketler kısa ve kesilmez: **Hepsi · Silme · Sessiz · Kapalı**
  (altında seçili modun tek satır açıklaması: "Yazıyor + yazıp sildi bildirimi" / "Sadece yazıp sildi bildirimi" / "Bildirim yok, kaydedilir" / "Hiç kaydedilmez").
  Altında "VIP — sessiz saatlerde de bildir" anahtarı. Kural yoksa segmentin üstünde küçük "Varsayılan kullanılıyor" notu; kural varsa "Varsayılana dön" metin butonu.
- **İstatistik:** 2×2 StatTile (Yazıp sildi · Gönderdi · Ort. yazma · En uzun). Hiç oturum yoksa bu bölüm yerine EmptyState "Henüz yazmadı".
- **Saat dağılımı** (yalnız ≥3 oturum varsa).
- **Geçmiş:** oturum listesi, kart başına durum rozeti + süre + saat (gün başlıklarıyla), sayfalı.

## E. Grup detayı — "Grup Nabzı"
- Üst çubuk: ← · amber grup avatarı · grup adı + "{n} üye · {m} kişi yazdı" · sağda `Chat` (WhatsApp'ı aç).
- **Şimdi yazıyor şeridi:** grupta açık oturum varsa, yan yana kişi çipleri (avatar 24 + ad + TypingDots), AccentCyan nabızlı kenarlık. Yoksa gizli.
- **Grup modu kartı:** aynı 4'lü segment (grubun tamamı için) + "Üye kuralları: {k}" bağlantısı.
- **Liderlik tablosu "En çok yazıp silenler"** (ilk 5): sıra numarası · avatar · ad (B kuralı) · yatay çubuk (genişlik = ghost/max, AccentRed 0.6) · sayı.
  Altında "Tüm üyeler" satırı → üye listesine.
- **Grup saat ısı haritası:** 7 satır (Pzt–Paz) × 24 sütun küçük kareler (10dp, 2dp aralık), yoğunluk AccentCyan alfa 0.12→1.0; "En hareketli: Çarşamba 22:00".
- **Üyeler** (genişletilebilir liste): her satır avatar · ad + alt satır (B) · sağda küçük sayaçlar · dokununca alt sayfa: o üyenin bu gruptaki modu (4'lü segment, participant kuralı) + "Kişi sayfasına git".
- **Grup geçmişi:** oturum kartları (gönderen adı kartın başlığında).

## F. Akış iyileştirmeleri
- Kart başlığı B kuralı (kayıtsızda "~ ad"), grupta ikinci satır amber grup adı.
- Kartta "N sinyal" rozeti kaldırıldı (kullanıcıya anlamsız); yerine süre + saat. Sinyal sayısı oturum detay alt sayfasında kalır.
- Durum pill'i dokunulabilir (A'daki duraklatma sayfası).
- Filtre çiplerinden "Canlı" yalnız açık oturum varken görünür.

## G. Ayarlar düzeni (yukarıdan aşağı)
1. **Bildirim kuralları** — Varsayılan birebir mod, varsayılan grup modu (4'lü kısa segment), "Kişi kuralları gruplarda da geçerli", **Sessiz saatler** (anahtar + iki saat butonu tek satırda "00:00 → 08:00" + gün çipleri), Hız sınırı kaydırıcısı, Sesli kayıt anahtarı, Gelişmiş (katlanır) zamanlamalar.
2. **Özel kurallar** — kurallı kişi/grup/üye listesi (B kuralıyla adlar) + sil.
3. Bağlantı · 4. Gizlilik rehberi · 5. Bildirimler & arka plan · 6. Veri · 7. Hakkında.
- Ayarlar her açılışta **en üstten** başlar.

## H. Buton denetimi kuralı
Ekrandaki **her** dokunulabilir öğe ya çalışır ya da hiç gösterilmez. Platformda karşılığı olmayan eylemler (masaüstünde pil, Android'de "daemon PID") gizlenir.

---

# v2.2 — "Sütlü Kahve" teması (2026-11-28) — GEÇERLİ TASARIM DİLİ

> Kullanıcının Notification Recorder için belirlediği asıl tasarım dili budur (NR `claude/notification-recorder-design-c025c7` dalı, v2.1.2).
> Bu bölüm önceki tüm renk/tipografi/şekil kurallarını (§1, "Dark Studio") **geçersiz kılar**. Ekran yapısı (v2.1 A–H) korunur, görünümü bu bölüme göre yeniden giydirilir.
> Kaynaklar: `docs/design/sutlu-kahve/NR-HANDOFF.md` (§2 tema, §3 ekran kalıpları), `docs/design/sutlu-kahve/NR-Theme.kt` (birebir renk/tipografi kodu),
> `docs/design/sutlu-kahve/mockups/*.dc.html` (inline stilli çizimler: ölçü, renk ve metinler oradan okunur). Fontlar: `app/shared/src/commonMain/composeResources/font/` (Fraunces, Nunito).

## K1. Tema
- `NR-Theme.kt` içindeki tüm renk sabitleri, `lightColorScheme` eşlemesi, avatar paletleri ve tipografi **aynı adlarla** `app/shared/.../ui/theme/Theme.kt`'ye taşınır
  (Compose Resources `Font(Res.font.…)` ile). Koyu tema yok. Sistem çubukları: Süt zemin (#F7F1E8), koyu ikonlar.
- Kartlar 22dp köşe, gölgesiz, 1dp #EADCC8 çizgi; chip ve butonlar tam yuvarlak; dokunma alanı ≥ 44dp; liste satırı ≥ 64dp; liste satırları tek kart içinde,
  ayırıcı avatarın sağından başlar. Emoji yok (bildirim metinleri dahil arayüzde ikon kullan). Saatler "22:17"; gün ayırıcıları "Bugün", "Dün", "25 Kas".
- Alt gezinme 80dp, krema zemin, üstte 1dp çizgi, seçili öğe 56×32 kurabiye (#E9D3B4) hap, etiket #4A2C17 kalın. Masaüstü rayı aynı renklerle.

## K2. Who Writes anlamsal renkleri (eski AccentX yerine)
| Durum | Metin/ikon | Kap (pill zemini) | Kenar | NR kaynağı |
|---|---|---|---|---|
| Yazıp sildi (abandoned) | #A8401A | #F8DED0 | #C46A45 | Tarçın |
| Gönderdi (sent) | #2F5E3A | #DDEBDA | #3F7D4E (0.5) | Sağlıklı yeşil |
| Yazıyor (canlı) | #6F4326 | #E9D3B4 | #6F4326 | Kahve / Kurabiye; nokta animasyonu kahve |
| Sesli (audio, mixed) | #5E3563 | #E5D5E3 | #5E3563 (0.4) | erik avatar paleti |
| Kısa dokunuş / bilinmiyor | #6E5A4A | #EFE4D4 | #D9C6AC | soluk metin / Latte |
| Grup etiketi | #3E6A58 | #DDEBE3 | — | Çay |
| Dinliyor hapı | #2F5E3A on #DDEBDA | | | Sağlıklı |
| Bağlanıyor / duraklatıldı | #6F4326 on #E9D3B4 | | | Kahve |
| Bağlantı yok / hata | #A3261C on #F8DED0, kenar #C7867E | | | Error |
| Mod pill'leri | Hepsi: kahve/kurabiye · Silme: tarçın · Sessiz: soluk/latte · Kapalı: latte + #A88E72 | | | |
| İstatistik ve ısı haritası | çubuk/kare #6F4326 alfa 0.15→1.0; liderlik çubuğu tarçın #A8401A 0.7 | | | |

## K3. Ekran uyarlamaları (NR kalıpları)
- **Akış (NR Main):** başlık "Akış" (Fraunces 30) + sağda Dinliyor hapı; 48dp tam yuvarlak arama (Latte zemin); **3'lü istatistik kartı**:
  Bugün · Yazıp sildi · Gönderdi (Fraunces 24 sayılar); yatay chip'ler (Tümü, Yazıp sildi, Gönderdi, Sesli, Gruplar; canlı varsa Canlı).
  Gün başlıkları altında **kişi/grup başına günde tek satır** (NR rehber mantığı): satır = avatar · başlık (B kuralı) · son durumun pill'i ·
  sağda saat · ikinci satır "Bugün 3 kez yazdı · 2 yazıp sildi"; canlı oturum varsa satır en üste çıkar ve kahve nokta animasyonu gösterir.
  Satıra dokunmak → **oturum detay alt sayfası (NR Detay):** başlıkta avatar + ad + "Bugün 14:25 · 3 oturum" + kapat; Süt zeminli kutuda o günün
  oturumları zaman çizelgesi gibi (her biri durum pill'i + süre + saat); tam genişlik ana buton "Tüm geçmişi aç" (kişi/grup detayı);
  3'lü kare buton: Kopyala (numara) / WhatsApp'ta aç / Kural; liste: "Bu kişiyi sustur", "Bu kayıtları sil" (tarçın, onaylı).
- **Sohbetler (NR Sohbetler):** başlık + arama ikonu; Kişiler/Gruplar chip'leri sayılı ("Kişiler 12", "Gruplar 3"); "Yalnız yazanlar" anahtarı;
  bölümler "KİŞİLER" / "GRUPLAR" (12sp/800 büyük harf, #8A6A4C, harf aralığı 1sp); satır sağında rozetler: "2 yazıp sildi" (tarçın etiket), oturum sayısı rozeti (kurabiye).
- **Kişi/Grup detayı (NR SohbetDetay):** üst çubuk geri · avatar · ad · "Rehberde kayıtlı değil · 5 oturum" · kopyala/WhatsApp; gün ayırıcılar;
  oturumlar beyaz "balon" kartlar (#FFFFFF, çizgi #EADCC8, 18dp köşe, gönderen köşesi 4dp); grupta balon üstünde gönderen adı (avatar renginde);
  yazıp sildi balonu tarçın kap + kesik çizgili kenar + "Yazdı ama göndermedi" etiketi; altta kilit ikonlu bilgi hapı "Mesaj içeriği okunmaz · cihazda saklanır".
  Mod kartı ve istatistik/Grup Nabzı bölümleri v2.1'deki gibi ama yeni temayla; alt gezinme detayda gizli.
- **Ayarlar (NR Ayarlar):** en üstte **"Dinleme sağlıklı" kartı** + 2×2 durum hücresi (WhatsApp bağlantısı, Bildirim izni, Pil, Otomatik başlatma;
  masaüstünde: Bağlantı, Arka plan servisi, Otomatik başlatma, Bildirimler). Eksik olan tarçın renkte, dokununca ilgili ayara gider.
  Ardından BİLDİRİM KURALLARI, ÖZEL KURALLAR, GİZLİLİK, SAKLAMA (7 gün / 30 gün / 180 gün / Süresiz segment), VERİ (Dışa aktar JSON · CSV,
  Test bildirimi, Yeniden bağlan), HAKKINDA; en altta çerçeveli kırmızı "Tüm geçmişi sil" (onaylı). Bağlantıdan çıkış "Hesap" bölümünde.
- **Eşleştirme:** aynı akış, Sütlü Kahve kartlarıyla; QR beyaz kart üstünde.
- Uygulama ikonu: krema zemin, kahve konuşma balonu, iki kahve bir tarçın nokta.
