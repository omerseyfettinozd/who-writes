# Kararlar

| Tarih | Karar | Gerekçe |
|---|---|---|
| 2026-11-28 | Çekirdek Go + whatsmeow, arayüz Compose Multiplatform | Tek çekirdek 3 platform, NR tasarım dili Compose ile birebir |
| 2026-11-28 | SQLite sürücüsü modernc.org/sqlite (cgo yok) | Windows/Linux/Android çapraz derleme |
| 2026-11-28 | Android çekirdeği gomobile ile süreç içi; masaüstü ayrı daemon + WS | Masaüstünde arayüz kapalıyken de algılama |
| 2026-11-28 | engine: COMPOSING→PAUSED geçişi TypingUpdated olayı yayınlar | §8 gereği açık oturumun paused durumu store/UI tarafında güncellenir |
| 2026-11-28 | rules.RateLimiter: limit <= 0 hız sınırını devre dışı (sınırsız) sayar | Ayarlarda 0 değeri tüm bildirimleri yanlışlıkla engellemesin |
| 2026-11-28 | `contacts.search_name` (Go tarafında Türkçe katlama) ve `lid_mappings` tablosu eklendi | Türkçe duyarlı aksansız isim araması ve kişi kaydı olmadan LID↔PN önbelleği |
| 2026-11-28 | Windows'ta go-toast/v2 güncelleme/kaldırma desteklemiyor; şimdilik her Show yeni toast | Açık iş: WinRT ToastNotificationHistory ile tag/group tabanlı değiştirme (Görev L) |
