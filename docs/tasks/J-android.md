# Görev J — Android uygulaması (gömülü çekirdek, servis, bildirimler)

Yazacağın dizin: `app/androidApp/` (+ `app/shared/src/androidMain/` gerekirse). `app/androidApp/libs/wwcore.aar` (gomobile, paket `io.whowrites.core.wwmobile`) hazır;
API'si: `Wwmobile.start(dataDir, sink, version)`, `Wwmobile.stop()`, `Wwmobile.call(json): String`, `Wwmobile.isRunning()`, `Wwmobile.networkChanged()`,
`Wwmobile.setTimeZone(id)`, `EventSink.onEvent(json)` — AAR'daki sınıfları `unzip -l` / javap ile doğrula.

- `EmbeddedCoreClient : CoreClient` — `call` → `Dispatchers.IO` üzerinde `Wwmobile.call`; olaylar → `SharedFlow`. `connection` her zaman Connected (servis çalışıyorsa).
- `CoreService` — foreground service, `foregroundServiceType="specialUse"` + `<property android:name="android.app.PROPERTY_SPECIAL_USE_FGS_SUBTYPE" android:value="WhatsApp typing presence listener"/>`,
  START_STICKY, `onCreate`: setTimeZone, `Wwmobile.start(filesDir/core)`. Kalıcı bildirim kanalı `service` (MIN): "Who Writes dinliyor" + özet (stats.overview ile dakikada bir güncelle).
  `ConnectivityManager.NetworkCallback` → `networkChanged()`. Process ölürse sistem yeniden başlatır.
- Bildirimler (DESIGN §4): EventSink'ten `notify.show`/`notify.dismiss` → `NotificationManagerCompat` (id = key.hashCode(), tag = key), kanallar `typing`, `ghost`, `health`, `service`;
  küçük ikon tek renkli vektör (`ic_stat_typing`), renk AccentCyan; içerik niyeti deep link `whowrites://contact/<senderId>`; eylemler "WhatsApp'ı aç", "Bu kişiyi sustur" (BroadcastReceiver → rules.set mode log).
  `settings.sound=false` → `setSilent(true)`.
- `BootReceiver` (BOOT_COMPLETED, LOCKED_BOOT_COMPLETED değil, MY_PACKAGE_REPLACED) → servisi başlat.
- İzinler: INTERNET, ACCESS_NETWORK_STATE, POST_NOTIFICATIONS, FOREGROUND_SERVICE, FOREGROUND_SERVICE_SPECIAL_USE, RECEIVE_BOOT_COMPLETED, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, WAKE_LOCK.
- `MainActivity` — servisi başlatır, `App(EmbeddedCoreClient, AndroidPlatformHooks)`; deep link intent'ini `App`'e iletir. Tema: edge-to-edge, sistem çubukları BgMain.
- `AndroidPlatformHooks` — Görev I'deki `PlatformHooks`'un tamamı (pil optimizasyonu Settings intent'i, üretici otomatik başlatma ekranları için bilinen intent listesi: Xiaomi, Huawei/Honor, Oppo, Vivo, Samsung; yoksa uygulama ayrıntıları).
- Uygulama ikonu: DESIGN §6'ya göre adaptive icon (vektör).
- R8/ProGuard: gomobile sınıfları için keep kuralları (`-keep class go.** { *; }` ve `-keep class io.whowrites.core.** { *; }`), release minify açık.
## Doğrulama
`cd app && ./gradlew :androidApp:assembleDebug :androidApp:assembleRelease` (release imzasız olabilir; `lint` hatası olmamalı: `:androidApp:lintDebug`).

## Ek (yönetici)
- `scripts/build-android-core.sh` dosyasını düzenlemene izin var: hedeflere `android/amd64` ekle (emülatör testi için) ve
  `-ldflags="-s -w" -trimpath` ile AAR boyutunu küçült; sonra betiği yeniden çalıştırıp AAR'ı yenile.
- Doğrulamaya ek: `~/Android/Sdk/emulator` ve `system-images` mevcut; bir x86_64 AVD varsa (`emulator -list-avds`) uygulamayı kurup başlat,
  `adb logcat` ile çekirdeğin başladığını (`Wwmobile.start` sonrası status olayı) gör ve raporla. AVD yoksa bunu söyle, oluşturma.
