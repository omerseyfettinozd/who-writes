# Görev K — Masaüstü uygulaması ve paketleme

Yazacağın dizin: `app/desktopApp/`, `app/shared/src/desktopMain/` (gerekirse), `scripts/package-desktop.sh`, `packaging/`.
- `main.kt`: `application { Window(...) }` 1180×760, min 900×600, ikon, başlık; `--minimized` ile başlatılınca pencere gizli değil — arayüz zaten daemon'dan ayrı,
  bu bayrak yalnızca daemon için. Pencere kapatılınca uygulama kapanır (daemon çalışmaya devam eder).
- `DesktopPlatformHooks` — Görev I `PlatformHooks`: `openWhatsApp` → `https://web.whatsapp.com` varsayılan tarayıcı (Desktop.browse; Linux'ta `xdg-open` yedek),
  pano AWT, bildirim izni/pil → no-op, `daemonInfo` → api.json + süreç bilgisi, `openAutostartSettings` no-op (ayar uygulama içinden).
- `WebSocketCoreClient` + `DaemonLauncher` (Görev E) kullanılır; daemon ikilisi paketin `resources` dizinine gömülür:
  compose `nativeDistributions.appResourcesRootDir` → `app/desktopApp/resources/{linux-x64,linux-arm64,windows-x64}/whowritesd[.exe]`
  (`compose.application.resources.dir` sistem özelliğinden bulunur).
- `scripts/package-desktop.sh`: önce `scripts/build-desktop.sh` (Go ikilileri) → resources'a kopyala → `./gradlew :desktopApp:packageDistributionForCurrentOS`
  (Linux: deb + rpm + AppImage destekleniyorsa; Windows paketleri yalnızca Windows'ta üretilebilir — betik bunu belirtir ve `createDistributable` ile taşınabilir zip yolu verir).
- Linux `.desktop` dosyası ve ikon paket içine; Windows için `.ico`.
## Doğrulama
`cd app && ./gradlew :desktopApp:compileKotlin :desktopApp:createDistributable` başarılı ve `scripts/package-desktop.sh` Linux paketlerini üretiyor.
