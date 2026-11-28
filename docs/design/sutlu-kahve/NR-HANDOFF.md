# Yeni tasarım "Sütlü Kahve" + kişi/grup rehberi: uygulama görevi

Bu belge Bildirim Kaydedici (Kotlin, Jetpack Compose, Material 3, Room) için iki işi tanımlar:

1. **Rehber sistemi:** Aynı kişiden ya da gruptan gelen her mesaj, ne zaman gelirse gelsin, tek sohbette toplanacak.
2. **Yeni arayüz:** "Sütlü Kahve" adlı açık tema ve yeniden düzenlenmiş ekranlar.

Referans çizimler `docs/design/mockups/*.dc.html` içinde. Bunlar inline stilli HTML; tüm renk, ölçü ve metinler oradan birebir okunabilir.

| Dosya | Ekran |
|---|---|
| Main.dc.html | Akış |
| Detay.dc.html | Bildirim detayı (bottom sheet) |
| Sohbetler.dc.html | Sohbetler listesi |
| SohbetDetay.dc.html | Sohbet detayı |
| Uygulamalar.dc.html | Uygulama kuralları |
| Ayarlar.dc.html | Ayarlar |
| TasarimSistemi.dc.html | Renk, yazı ve bileşen kuralları |

---

## 1. Rehber sistemi (öncelikli)

### Sorun

Bugün `ExtractedNotification.conversationKey()` değeri `paket::başlık.lowercase()`. Başlık değişince aynı kişi ya da grup farklı anahtara düşüyor ve birden fazla blokta görünüyor. Başlığın değiştiği durumlar:

- "Mehmet (2 mesaj)", "Mehmet: 3 yeni mesaj"
- Grup için "Au: Mehmet", "Au (5 mesaj)"
- WhatsApp'ın "WhatsApp" başlıklı çoklu sohbet özet bildirimi; satırları "Mehmet: …" ve "Au: Ali: …" biçiminde

Akış ekranında da her bildirim ayrı bir kart, bu yüzden aynı kişi gün içinde defalarca ayrı blok olarak görünüyor.

### İstenen davranış (WhatsApp'taki rehber mantığı)

- **Yeni Room tablosu `contacts`:**
  - Alanlar: `id` (PK, autoGenerate), `packageName`, `displayName`, `normalizedName`, `isGroup`, `stableKey` (nullable), `createdAt`, `lastActivityAt`.
  - Benzersiz indeks: (`packageName`, `isGroup`, `normalizedName`).
- **Yeni tablo `contact_aliases`:**
  - Alanlar: `aliasKey` (PK; ör. `pkg|shortcut:<id>`, `pkg|tag:<jid>`, `pkg|name:<normalized>`), `contactId`.
- **`ContactResolver`** (domain katmanı, saf Kotlin, birim test edilebilir). Bir bildirim ya da mesaj için şu öncelik sırasıyla kişiyi bulur, bulamazsa oluşturur:
  1. `Notification.shortcutId` (`StatusBarNotification.notification.shortcutId`). `RawNotificationPayload`'a eklenecek.
  2. JID benzeri `notificationTag` (`…@s.whatsapp.net`, `…@g.us`); `@g.us` grup demektir.
  3. `MessagingStyle` `Person.key` / `uri` (varsa).
  4. Normalize edilmiş ad. Normalizasyon adımları:
     - küçük harfe çevir (Türkçe locale);
     - baştaki ve sondaki boşlukları, görünmez karakterleri ve emoji varyasyon seçicilerini at;
     - " (N mesaj)", " (N messages)", ": N yeni mesaj", "N new messages" eklerini sil;
     - grup başlığındaki "Grup: Gönderen" biçimini grup adı + gönderen olarak ayır.

  Bulunan her yeni anahtar alias olarak kaydedilir. Böylece daha sonra yalnızca adla gelen bildirim de aynı kişiye bağlanır.
- **Özet bildirimler:** Başlığı uygulama adı olan özet bildirim (ör. "WhatsApp") kendi sohbetini oluşturmaz. Satırları ayrıştırılıp her biri ilgili kişinin ya da grubun sohbetine yazılır ("Au: Ali: selam" → grup Au, gönderen Ali).
- **`chat_messages.conversationKey`** artık `contact:<id>` olur. Mesaj fingerprint'i de başlık yerine `contactId` ile üretilir, böylece başlık değişse de mükerrer kayıt oluşmaz.
- **Silinen mesaj kurtarma ve geri çekme mantığı** (`findDeletedOriginalsFromActiveDiff`, `markRecalledByFingerprint`) kişi anahtarıyla çalışmaya devam etmeli. Bozulmamalı.
- **Room migration 4 → 5:**
  - `contacts` ve `contact_aliases` tablolarını oluştur.
  - Mevcut `chat_messages` kayıtlarındaki her farklı `conversationKey` için `ContactResolver` ile kişi çöz; aynı kişiye düşenleri tek `contact:<id>` altında birleştir.
  - `uniqueFingerprint` çakışmalarını kopyaları silerek çöz.
  - `fallbackToDestructiveMigration` KULLANMA; kullanıcı verisi korunmalı.
- **Elle birleştirme:** Sohbetler listesinde uzun basınca "Başka sohbetle birleştir" seçeneği çıkar. Seçilen iki kişinin mesajları tek kişide birleşir ve alias'ları taşınır. Yanlış bölünmüş kişiler böyle düzeltilebilir.
- **Gruplar:** Grup mesajları da tek grup sohbetinde toplanır. Grup içinde gönderen adı mesaj balonunun üstünde gösterilir.

### Ekranlara etkisi

- **Akış:** Her bildirim için ayrı kart yok. Gün başlıkları altında **kişi/grup başına günde tek satır** var: son mesajlar, "bugün 9 mesaj", medya küçük resimleri, kurtarılan silinmiş mesaj kutusu. Yeni mesaj gelince satır en üste çıkar. Satıra dokunmak bildirim detayını açar.
- **Sohbetler:** Kişi başına tek satır. İki bölüm: "KİŞİLER VE GRUPLAR" (sohbet uygulamaları) ve "UYGULAMA BİLDİRİMLERİ" (Duolingo gibi sohbet olmayan bildirimler).

### Testler (`app/src/test/...`)

- `ContactResolverTest`:
  - "Mehmet", "Mehmet (2 mesaj)" ve "mehmet " aynı kişiye düşer.
  - Shortcut id'si aynı, adı farklı bildirimler aynı kişiye düşer.
  - "Au: Mehmet" grup Au'ya, gönderen Mehmet olarak düşer.
  - "WhatsApp" özetindeki satırlar doğru kişilere dağılır.
  - Farklı paketlerdeki aynı ad ayrı kişidir.
- Mevcut `NotificationExtractorTest` ve `PolicyAndExportTest` geçmeye devam etmeli.

---

## 2. "Sütlü Kahve" teması

`ui/theme/Theme.kt` içindeki koyu lacivert ve turkuaz paleti tamamen kaldırılıp `lightColorScheme` ile değiştirilir.

| Rol | Ad | Hex |
|---|---|---|
| background | Süt | #F7F1E8 |
| surface | Krema (kartlar) | #FFFBF5 |
| surfaceVariant | Latte (arama, segment zemini) | #EFE4D4 |
| surfaceContainerHigh (ikincil buton zemini) | — | #F1E6D6 |
| primary | Kahve | #6F4326 |
| onPrimary | — | #FFF6EC |
| primaryContainer | Kurabiye (seçili nav, sayaç rozeti) | #E9D3B4 |
| onPrimaryContainer | — | #4A2C17 |
| onBackground / onSurface | Espresso | #2B1D14 |
| ikincil metin | — | #4A3A2E |
| onSurfaceVariant (soluk metin) | — | #6E5A4A |
| bölüm başlığı | — | #8A6A4C |
| outlineVariant (kart çizgisi) | — | #EADCC8 |
| ayırıcı | — | #F0E4D3 |
| chip çizgisi | — | #D9C6AC |
| Silinen / kurtarıldı | Tarçın | metin #A8401A, koyu #8E3414, kap #F8DED0 |
| Medya | Çay | #3E6A58, kap #DDEBE3, kap metni #2E5245 |
| Dinliyor / sağlıklı | — | #3F7D4E, kap #DDEBDA, kap metni #2F5E3A |
| error | — | #A3261C |

Avatar renkleri (zemin / harf), kişi id'sine göre sırayla atanır:

- karamel #EBCFA8 / #6B3F1A
- gül #F2D2C6 / #7A3423
- adaçayı #D9E4CF / #3D5A2E
- erik #E5D5E3 / #5E3563

**Yazı tipleri** (`res/font` altına indirilebilir font veya `androidx.compose.ui.text.googlefonts`):

- **Başlıklar:** Fraunces. Ekran başlığı 30sp/700, sayfa başlığı 20sp/700, istatistik sayıları 24sp/700.
- **Gövde:** Nunito. Satır başlığı 16sp/700, mesaj 15sp (satır 21sp), ikincil 13sp, bölüm etiketi 12sp/800 büyük harf, harf aralığı 1sp.

**Biçim kuralları:**

- **Köşeler:** kart 22dp; mesaj balonu 18dp, gönderen köşesi 4dp; chip ve buton tam yuvarlak; uygulama ikonu kutusu 12dp.
- **Kartlar:** gölge yok, 1dp #EADCC8 çizgi. Liste satırları tek kart içinde, ayırıcı avatarın sağından başlar.
- **Dokunma alanı:** her dokunulabilir öğe en az 44dp. Liste satırı en az 64dp.
- **İkonlar:** Material Symbols Rounded veya çizgi ikonlar. Emoji kullanılmaz (ör. "📷 Bir fotoğraf gönderdi" yerine ikon + "Fotoğraf").
- **Alt gezinme:** 80dp yükseklik, krema zemin, üstte 1dp çizgi. Seçili öğe 56×32 kurabiye rengi hap içinde, metin #4A2C17 kalın.
- **Saatler:** "22:17" biçiminde, saniye yok. Gün ayırıcıları "Bugün", "Dün", "25 Kas".

## 3. Ekran ekran

- **Akış:** Başlık "Akış" ve "Dinliyor" hapı. Altında 48dp yuvarlak arama, 3'lü istatistik kartı (bugün / silinen kurtarıldı / medya) ve yatay chip'ler: Tümü, Silinenler, Medya, Çoklu mesaj, Uygulama. Ardından gün başlığı ve kişi başına satırlar (bkz. 1).
- **Bildirim detayı (ModalBottomSheet):**
  - Başlıkta avatar ve uygulama rozeti, ad, "WhatsApp · Bugün 22:17 · 2 mesaj" ve kapat butonu.
  - Süt zeminli kutuda mesaj balonları.
  - Tam genişlikte "Tüm sohbeti aç" ana butonu.
  - 3'lü kare buton: Kopyala / Paylaş / Uygulamada aç (bildirimin contentIntent'i varsa).
  - Liste: "X'i kaydetme", "Bu kaydı sil" (kırmızı).
  - En altta soluk paket adı ve stil.
- **Sohbetler:** Başlık ve arama ikonu, sayılı uygulama chip'leri, iki bölüm, satır sağında medya sayısı / "1 silinen" etiketi / mesaj sayısı rozeti.
- **Sohbet detayı:**
  - Üst çubuk: geri, avatar, ad, "WhatsApp · 9 mesaj · 2 medya", ara ve menü.
  - Gün ayırıcı ve beyaz balonlar (çizgi #EADCC8). Aynı göndericiden art arda gelen balonların köşeleri birleşir.
  - Fotoğraflar 2'li ızgara. Video küçük resmi oynat butonu ve süreyle. Sesli mesaj oynat butonu ve dalga biçimiyle.
  - Kurtarılan silinmiş mesaj: tarçın kap rengi, kesik çizgili kenar, "Gönderen sildi · kurtarıldı" etiketi.
  - Tek seferlik medya: latte balonda bilgi ikonu ve "Tek seferlik fotoğraf · içerik bildirimde yoktu".
  - Altta kilit ikonlu bilgi hapı: "Yalnız gelen bildirimler · cihazda saklanır". Alt gezinme bu ekranda gizli.
- **Uygulamalar:**
  - 3'lü segment: Hepsi / Sadece seçtiklerim / Hariç tut.
  - Kurabiye renkli özet kutusu: "3 uygulama kaydediliyor…".
  - Arama, "+ Mesajlaşma uygulamaları" ve "Sistem" chip'leri.
  - "SEÇİLENLER" ve "DİĞER UYGULAMALAR" bölümleri, her satırda switch.
- **Ayarlar:**
  - En üstte "Kayıt sağlıklı" kartı ve 2×2 durum hücreleri (izin, servis, pil, otomatik başlatma). Eksik olan tarçın renkte ve dokununca ayara gider.
  - SAKLAMA: 7 gün / 30 gün / Süresiz segmenti.
  - VERİ: Dışa aktar (JSON · CSV), Test bildirimi, Servisi yeniden bağla.
  - En altta çerçeveli kırmızı "Tüm kayıtları sil" (onay diyaloğuyla).

## 4. Sınırlar

- Bildirim yakalama, medya kaydı ve watchdog/servis davranışı değişmez. Yalnız gruplama ve UI değişir.
- Uygulama versiyonu `2.1.0` yapılır (`versionCode` bir artırılır).
- İşin sonunda `./gradlew :app:testDebugUnitTest :app:assembleDebug` geçmeli.
