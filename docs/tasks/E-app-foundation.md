# Görev E — app/ iskeleti, tema, bileşenler, API istemcisi

Yazacağın dizin: `app/` (yalnızca). Go çekirdeği başka ajanlarda yazılıyor; ona dokunma.
Önce `AGENTS.md`, `docs/ARCHITECTURE.md` (§3, §9 API sözleşmesi) ve `docs/DESIGN.md`'yi baştan sona oku.
Tema referansı (birebir aynı dil): `/home/chaple/Belgeler/notification-recorder/app/src/main/java/com/omer/bildirimkaydedici/ui/theme/Theme.kt`
ve `.../ui/components/CommonComponents.kt` (yalnızca okumak için).

## Gradle yapısı
- `app/settings.gradle.kts`, `app/build.gradle.kts`, `app/gradle/libs.versions.toml`, Gradle wrapper 9.9.3
  (wrapper'ı üret: sistemde `gradle` var → `cd app && gradle wrapper --gradle-version 9.9.3`).
- Sürümler: Kotlin 2.4.21, Compose Multiplatform 1.12.2 (`org.jetbrains.compose`, `org.jetbrains.kotlin.plugin.compose`),
  AGP 9.5.3, kotlinx-serialization-json 1.13.0, kotlinx-coroutines 1.11.0, ktor 3.6.2 (client-core, client-cio, client-websockets),
  `org.jetbrains.androidx.navigation:navigation-compose` 2.10.0, `org.jetbrains.androidx.lifecycle:lifecycle-viewmodel-compose` (CMP 1.12 ile uyumlu en güncel kararlı — maven'dan doğrula),
  material-icons-extended (CMP'nin `compose.materialIconsExtended` ya da güncel koordinatı — doğrula). JDK toolchain 21 (`~/.gradle/jdks` içinde mevcut, foojay resolver ekle).
- Modüller:
  - `:shared` — KMP: `jvm("desktop")` + Android hedefi. AGP 9'da KMP Android kütüphanesi için `com.android.kotlin.multiplatform.library` eklentisini kullan
    (namespace `io.whowrites.shared`, compileSdk 36, minSdk 26). commonMain: tema, bileşenler, modeller, CoreClient, ViewModel'ler (sonraki görev), Compose Resources (strings tr/en).
  - `:androidApp` — `com.android.application` (applicationId `io.whowrites.app`, compileSdk 36, targetSdk 36, minSdk 26, versionName "2.0.0"). Bu görevde yalnızca `MainActivity` tema + boş `App()` gösterir.
  - `:desktopApp` — `org.jetbrains.kotlin.jvm` + compose desktop, `mainClass = io.whowrites.desktop.MainKt`, nativeDistributions: Deb, Rpm, AppImage? (CMP destekliyorsa), Msi, Exe; packageName "WhoWrites".
    Pencere: 1180×760, min 900×600, başlık "Who Writes".
- `ANDROID_HOME=/home/chaple/Android/Sdk` (local.properties: sdk.dir). Android platform 36 ve build-tools 36 kurulu.

## shared/commonMain içeriği (paket `io.whowrites`)
1. `ui/theme/Theme.kt` — DESIGN §1 belirteçleri **aynı adlarla** (BgMain … AccentPurple), `WhoWritesTheme {}`, tipografi tablosu,
   ek `object Dimens` (boşluk ölçeği, köşeler), `object Shapes` (Card 14, Field 12, Chip 10, Button 9, Pill 8, StatBox 12).
2. `ui/components/` — `StatusPill`, `EmptyStateView`, `ConfirmActionDialog` (NR'deki ile aynı görünüm), `WwCard` (14dp/1dp kenar/16dp iç),
   `WwSearchField`, `WwFilterChip`/`FilterChipRow` (yatay kaydırma), `Avatar` (baş harf, isim hash'ine göre renk; DESIGN §1.4),
   `TypingDots` (DESIGN §1.5 animasyonu), `SessionStateBadge` (DESIGN §1.2 tablosu: renk + etiket + ikon), `ModePill` (DESIGN §3.2),
   `StatTile`, `HourHistogram` (Canvas, DESIGN §3.2), `SegmentedSelector`, `SectionHeader` (gün başlıkları), `SettingsCard`, `SwitchRow`, `SliderRow`.
   Her bileşen için `@Preview` gerekmez ama hepsi derlenmeli ve sonraki görevde kullanılacak; parametreleri açık ve belgeli olsun.
3. `model/` — ARCHITECTURE §9.2 tiplerinin `@Serializable` karşılıkları (Status, Me, Session, Contact, Rule, Settings, QuietHours, Timing,
   Overview, ContactStats, Notification, ListResult<T>), alan adları JSON ile birebir.
4. `core/CoreClient.kt` — arayüz:
   ```kotlin
   interface CoreClient {
     val events: SharedFlow<CoreEvent>          // status.changed, pair.qr, pair.code, pair.success, session.upsert, contacts.changed
     val connection: StateFlow<ClientConnection> // Connecting, Connected, Failed(reason)
     suspend fun <T> call(method: String, params: JsonElement?, deserializer: DeserializationStrategy<T>): T  // RpcException(code,message)
     fun close()
   }
   ```
   + tip güvenli sarmalayıcı `class CoreApi(client)` — §9.1 tablosundaki **her** yöntem için suspend fonksiyon (statusGet, pairStart(qr|code, phone), pairCancel,
   accountLogout, sessionsList(...), sessionsDelete, statsOverview, statsContact, contactsList, groupsParticipants, rulesList, rulesSet, rulesDelete,
   settingsGet, settingsSet(patch: JsonObject), notifyTest, dataExport).
   + `sealed class CoreEvent` her olay için.
   + `JsonRpcCodec` (zarf kodlama/çözme, id eşleme) — commonMain'de, saf ve **birim testli** (commonTest).
5. desktopMain: `WebSocketCoreClient` (ktor CIO): veri dizinindeki `api.json`'dan port/token okur (Linux `$XDG_DATA_HOME/who-writes` ya da `~/.local/share/who-writes`,
   Windows `%APPDATA%\WhoWrites`), bağlanır, ilk mesaj `auth`, istek/yanıt eşleme, olayları yayınlar, koparsa üstel geri çekilmeyle (0.5s→10s) yeniden bağlanır.
   `DaemonLauncher`: daemon çalışmıyorsa (api.json yok veya bağlantı reddedildi) uygulama dizininin yanındaki `whowritesd`/`whowritesd.exe`'yi başlatır
   (bulunamazsa PATH), 10 sn içinde bağlanamazsa Failed.
6. androidMain: `EmbeddedCoreClient` için yalnızca arayüz uygulayan iskelet **yazma** — o, AAR hazır olunca yazılacak. Bunun yerine
   `expect/actual` gerekmiyorsa hiç koyma.
## Doğrulama (zorunlu)
`cd app && ./gradlew :shared:desktopTest :desktopApp:compileKotlin :androidApp:assembleDebug` başarılı olmalı. Takılırsan hatayı raporla.
