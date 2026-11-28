# Who Writes v2

WhatsApp'ta sana kim yazıyor, kim yazıp siliyor — anında bildirim. Windows, Linux ve Android.

Resmi olmayan bir istemcidir; WhatsApp ile bağlantılı değildir. Ayrıntılar için "Gizlilik ve risk" bölümüne bak.

## Ne yapar

- **Yazıyor bildirimi:** Biri sana (ya da bir gruba) yazmaya başladığında anında bildirim gösterir.
- **Yazıp sildi tespiti:** Yazıp göndermeden vazgeçen kişiyi, ne kadar yazdığıyla birlikte bildirir.
- **Sesli kayıt vazgeçme:** Sesli kayıt başlatıp göndermeden bırakanları ayrıca tanır.
- **Gruplar:** Grup sohbetlerini ve gruptaki tek tek kişileri ayrı ayrı izler.
- **Mod:** Kişi, grup ya da grup katılımcısı bazında ayarlanır:
  - *Her şey*: yazıyor ve yazıp sildi bildirimleri
  - *Sadece silme*: yalnızca yazıp sildi bildirimi
  - *Sessiz kayıt*: bildirim yok, geçmişe kaydet
  - *Kapalı*: bildirim yok, hiçbir şey kaydetme
- **VIP:** Seçili kişiler sessiz saatlerde de bildirim gönderir.
- **Sessiz saatler:** Başlangıç/bitiş saati ve günlere göre bildirimleri susturur.
- **Duraklatma:** Bildirimleri belirli bir süre için durdurur; kayıt devam eder.
- **Hız sınırı:** Bir gönderenden on dakikada gelen yeni bildirim sayısını sınırlar.
- **Geçmiş ve istatistik:** Oturumları listeler, filtreler ve kişi başına istatistik gösterir (saat ve gün dağılımı dahil).
- **Dışa aktarma:** Geçmişi JSON ya da CSV olarak dışa aktarır.
- **Kalıcı oturum:** WhatsApp oturumu cihazda saklanır; uygulama açılışta otomatik yeniden bağlanır.

## Nasıl çalışır

Uygulama WhatsApp'a bağlı cihaz (linked device) olarak `whatsmeow` kütüphanesiyle bağlanır. Sunucu, bağlı cihazlara `composing` (yazıyor) ve `paused` (durdu) sinyalleri gönderir; bunlar yalnızca cihaz çevrimiçi göründüğünde iletildiği için uygulama bağlandıktan sonra kendini "available" olarak bildirir. Her sohbet ve gönderen için bir yazma oturumu yönetilir: `composing` ile başlar, `paused` ile bekleme süresine girer ve mesaj gelirse `sent` olarak kapanır. Mesaj gelmeden süre dolarsa `abandoned` (yazıp sildi) olur; çok kısa tek dokunuşlar `blip` sayılıp bildirilmez. Oturum kapandıktan sonra kısa bir pencere içinde gelen mesaj sonucu `sent` olarak düzeltir ve bildirimi geri çeker. Mesaj içerikleri hiçbir zaman saklanmaz, yalnızca yazma meta verisi (zaman, süre, sinyal sayısı) tutulur ve hiçbir veri cihaz dışına çıkmaz.

## Mimari

```
who-writes/
├── core/          Go modülü: engine (oturum durum makinesi), rules, store (SQLite),
│                  wa (whatsmeow adaptörü), notify, api (JSON-RPC + WebSocket),
│                  service, mobile (gomobile, `wwmobile`), cmd/whowritesd (masaüstü daemon)
├── app/           Compose Multiplatform (Gradle)
│   ├── shared/        ortak arayüz, ViewModel'ler, CoreClient arayüzü
│   ├── androidApp/    Android uygulaması, gömülü çekirdek (.aar), ön plan servisi
│   └── desktopApp/    Masaüstü JVM uygulaması (Windows/Linux), WebSocket istemcisi
├── packaging/     Masaüstü paket kaynakları (desktop dosyası, ikonlar)
├── scripts/       Derleme ve paketleme betikleri
└── docs/          ARCHITECTURE.md, DESIGN.md, DECISIONS.md
```

| Platform | Çekirdek nerede | Arayüz çekirdeğe nasıl ulaşır | Bildirimi kim gösterir |
|---|---|---|---|
| Linux | `whowritesd` arka plan süreci (systemd --user veya XDG autostart) | WebSocket `ws://127.0.0.1:<port>/rpc` + token | daemon, D-Bus `org.freedesktop.Notifications` |
| Windows | `whowritesd.exe` (HKCU Run ile otomatik başlar) | aynı | daemon, Windows toast |
| Android | `.aar` olarak uygulamanın içinde, `CoreService` (foreground service) | Süreç içi: `wwmobile.Call` + olay geri çağrısı | Kotlin, NotificationCompat |

Veri dizini: Linux `$XDG_DATA_HOME/who-writes` (yoksa `~/.local/share/who-writes`), Windows `%APPDATA%\WhoWrites`, Android uygulamanın `filesDir/core` dizini.

## Derleme

Gereksinimler:

- Go 1.27, `~/.local/go` altında kurulu olmalı (betikler `PATH`'e bu yolu ekler).
- JDK 21 toolchain.
- Android SDK 36/37 ve NDK 28.2 (`ANDROID_HOME` varsayılan olarak `~/Android/Sdk`).

Çekirdek testleri, vet ve çapraz derleme kontrolü:

```bash
scripts/check-go.sh ./...
```

Masaüstü daemon ikilileri (linux-amd64, linux-arm64, windows-amd64) `dist/` altına derlenir:

```bash
scripts/build-desktop.sh
```

Android için çekirdek AAR'ı (`app/androidApp/libs/wwcore.aar`):

```bash
scripts/build-android-core.sh
```

Android APK (release):

```bash
cd app && ./gradlew :androidApp:assembleRelease
```

Masaüstü paketleri (Linux'ta tar.gz, zip; uygun araçlar varsa deb, rpm, AppImage):

```bash
scripts/package-desktop.sh
```

## Gizlilik ve risk

- Bu uygulama WhatsApp'ın resmi bir ürünü değildir. WhatsApp'ın kullanım koşulları resmi olmayan istemcileri yasaklayabilir; hesabınız kısıtlanabilir ya da kapatılabilir. Riski kendiniz üstlenirsiniz.
- Uygulamanın yazıyor bilgisini alabilmesi için kendi çevrimiçi durumunuzu açık tutmanız gerekir. Bunu önlemek için WhatsApp'ta şu ayarları yapın:
  - Ayarlar → Gizlilik → Son görülme ve çevrimiçi
  - Son görülme: **Hiç kimse**
  - Çevrimiçi: **Son görülme ile aynı**
- Tüm veriler (WhatsApp oturum anahtarları, uygulama veritabanı, kayıtlar) yalnızca bu cihazda tutulur. Telemetri yoktur, sunucu yoktur. Yerel API yalnızca `127.0.0.1` üzerinde dinler ve rastgele bir token ister; token dosyası 0600 izinlidir.
- Loglarda telefon numaraları maskelenir.

## Bilinen sınırlar

- Windows bildirimlerinde WinRT toast yolu gerçek Windows üzerinde henüz test edilmedi. Hata durumunda `go-toast` yedeğine geçilir.
- Windows `.msi` ve `.exe` paketleri yalnızca Windows üzerinde (jpackage ve WiX ile) üretilebilir; Linux'ta yalnızca zip/dizin çıktısı alınır.
- `.deb` paketi için `dpkg-deb` ve `fakeroot`, `.rpm` paketi için `rpmbuild` gerekir; eksikse ilgili paket atlanır.
