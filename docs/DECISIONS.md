# Kararlar

| Tarih | Karar | Gerekçe |
|---|---|---|
| 2026-11-28 | Çekirdek Go + whatsmeow, arayüz Compose Multiplatform | Tek çekirdek 3 platform, NR tasarım dili Compose ile birebir |
| 2026-11-28 | SQLite sürücüsü modernc.org/sqlite (cgo yok) | Windows/Linux/Android çapraz derleme |
| 2026-11-28 | Android çekirdeği gomobile ile süreç içi; masaüstü ayrı daemon + WS | Masaüstünde arayüz kapalıyken de algılama |
| 2026-11-28 | Android `compileSdk = 37` (`targetSdk = 36`, `minSdk = 26`) | CMP 1.12.2 (`androidx.compose` 1.12.1), `navigation-compose` 2.10.0 ve `lifecycle` 2.11.0 AAR metadata'sı `minCompileSdk=37` istiyor |
| 2026-11-28 | CMP bağımlılıkları: `lifecycle-viewmodel-compose` 2.11.0, `material3` 1.9.0, `material-icons-extended` 1.7.3, desktop paket formatlarına `AppImage` dahil | Maven Central güncel kararlı sürümleri ve CMP 1.12.2 uyumu |
| 2026-11-28 | engine: COMPOSING→PAUSED geçişi TypingUpdated olayı yayınlar | §8 gereği açık oturumun paused durumu store/UI tarafında güncellenir |
| 2026-11-28 | rules.RateLimiter: limit <= 0 hız sınırını devre dışı (sınırsız) sayar | Ayarlarda 0 değeri tüm bildirimleri yanlışlıkla engellemesin |
| 2026-11-28 | `contacts.search_name` (Go tarafında Türkçe katlama) ve `lid_mappings` tablosu eklendi | Türkçe duyarlı aksansız isim araması ve kişi kaydı olmadan LID↔PN önbelleği |
| 2026-11-28 | Windows'ta go-toast/v2 güncelleme/kaldırma desteklemiyor; şimdilik her Show yeni toast | Açık iş: WinRT ToastNotificationHistory ile tag/group tabanlı değiştirme (Görev L) |
| 2026-11-28 | Windows bildirimleri için Yaklaşım 1: `core/notify/internal/winrt/` altında saf Go WinRT COM bağlamaları (`go-ole` + `x/sys/windows`, kilitli MTA iş parçacığı) | `saltosystems/winrt-go` Windows.UI.Notifications içermediği için yalnızca gereken 7 WinRT arayüzü doğrudan Windows SDK başlıklarından tanımlandı; ek bağımlılık ve PowerShell alt süreci yok |
| 2026-11-28 | `App(modifier)` parametresiz uyumluluk aşırı yüklemesi korundu; `kotlinx-datetime:0.7.1` eklendi | Android/Desktop giriş noktaları gerçek `CoreClient`/`PlatformHooks` geçilene kadar derlensin (sahte veri olmadan bağlantı hatası gösterir) |
| 2026-11-28 | Masaüstü sistem tepsisi `core/internal/desktop/` içinde doğrudan `godbus/dbus/v5` (Linux SNI+DBusMenu) ve `golang.org/x/sys/windows` (Win32 `Shell_NotifyIconW`) ile yazıldı | `fyne.io/systray` `core/go.mod`/`go.sum` içinde bulunmadığından `go.mod` değiştirilmeden `CGO_ENABLED=0` çapraz derleme, global durumsuz yapı ve Linux SNI yokluğu algılaması sağlandı |
| 2026-11-28 | `stats.overview` `sinceMs` verilirse `week` sayaçları son 7 gün yerine [sinceMs, şimdi) aralığını sayar | Sözleşmeyi değiştirmeden `sinceMs` parametresini işlevsel kılar |
