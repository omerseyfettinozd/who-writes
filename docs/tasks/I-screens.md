# Görev I — Ekranlar, ViewModel'ler, gezinme (shared/commonMain)

Yazacağın dizin: `app/shared/src/commonMain/` (+ `commonTest`), gerekirse `app/shared/build.gradle.kts`'ye bağımlılık.
Mevcut tema, bileşenler, modeller, `CoreClient`/`CoreApi` (Görev E) hazır: **yeniden yazma, kullan**. Eksik bileşen gerekiyorsa `ui/components/` içine ekle.
`docs/DESIGN.md` §2–§3 ve §5'i **madde madde** uygula; her madde ekranda karşılık bulmalı. Sahte/sabit veri yok, her şey CoreApi'den.

## Yapı
- `App(client: CoreClient, platform: PlatformHooks)` kök composable. `PlatformHooks` arayüzü (commonMain): `openWhatsApp()`, `copyToClipboard(text)`,
  `requestNotificationPermission()`, `isIgnoringBatteryOptimizations(): Boolean?` (masaüstünde null), `requestIgnoreBatteryOptimizations()`,
  `openAutostartSettings()`, `openNotificationChannelSettings()`, `daemonInfo(): String?` (masaüstü "çalışıyor (PID …)"), `appVersion: String`, `isDesktop: Boolean`.
  Platforma özgü olanlar her platform görevinde uygulanacak; burada yalnızca arayüz + kullanım.
- Gezinme: `navigation-compose`; rotalar `feed`, `contacts`, `contact/{id}`, `rules`, `settings`, `onboarding`. Deep link `whowrites://contact/<id>` için `App`'e `initialRoute`/`pendingDeepLink` parametresi.
- Uyarlanabilir yerleşim (DESIGN §2): `BoxWithConstraints`/WindowSizeClass — <600dp alt NavigationBar, ≥600dp NavigationRail, ≥1000dp iki panel (Akış ve Kişiler).
  Masaüstü kısayolları (Ctrl+F, Ctrl+1..4, Esc) `onPreviewKeyEvent` ile kökte.
- ViewModel'ler (`androidx.lifecycle.ViewModel` KMP): `AppViewModel` (status, eşleşme durumu, olay dağıtımı), `FeedViewModel` (filtre, arama 300ms debounce,
  sayfalama `before` imleci, `session.upsert` ile canlı güncelleme/ekleme/sıralama, canlı şerit, özet satırı için `stats.overview`, saniyelik tik ile canlı süre),
  `ContactsViewModel`, `ContactDetailViewModel` (stats.contact, oturum listesi, kural set/sil, grup katılımcı kuralları), `RulesViewModel` (settings + rules),
  `SettingsViewModel`, `OnboardingViewModel` (yöntem, QR yenileme, kod, başarı → izin adımları). Hepsi `StateFlow<UiState>`; hata durumları UiState'te.
- QR çizimi: harici görsel yok; QR kodlayıcıyı commonMain'de saf Kotlin ile yaz (`qr/QrEncoder.kt`, byte modu, hata düzeltme M, sürüm otomatik 1–40 — en az whatsmeow QR uzunluğu (~240 karakter) için doğru çalışmalı)
  ve `Canvas` ile çiz. **QrEncoder için commonTest'te bilinen vektörlerle test yaz** (örn. "HELLO WORLD" M seviyesi matris karşılaştırması ya da format/sürüm bitleri ve maske doğrulaması).
- Metinler: `composeResources/values/strings.xml` (tr) ve `values-en/strings.xml`; DESIGN'deki tüm Türkçe metinler.
- Tarih/saat biçimleri: kotlinx-datetime (gerekirse bağımlılık ekle), "BUGÜN/DÜN/25 KASIM", "21:42", süre "14 sn"/"2 dk 5 sn".
- Desktop & Android ortak: liste performansı için `key = session.id`, `animateItem()`.

## Doğrulama
`cd app && ./gradlew :shared:desktopTest :desktopApp:compileKotlin :androidApp:assembleDebug` başarılı. ViewModel'ler için sahte CoreClient ile en az
FeedViewModel (sayfalama + canlı upsert + filtre) ve OnboardingViewModel (olay akışı) testleri commonTest'te.
