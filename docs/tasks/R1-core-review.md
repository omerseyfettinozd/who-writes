# Görev R1 — Çekirdek kod incelemesi (YALNIZCA OKU, DOSYA DEĞİŞTİRME)

`core/` altındaki engine, rules, store, wa, notify, service, api paketlerini `docs/ARCHITECTURE.md` ve `docs/DESIGN.md` §4'e karşı incele.
Hiçbir dosyayı değiştirme; yalnızca rapor yaz. Testleri çalıştırabilirsin (`scripts/check-go.sh ./...`).

Özellikle ara:
1. Sözleşme ihlalleri: JSON alan adları (§9.2), yöntem adları/parametreleri (§9.1), olay adları (§9.3), hata kodları.
2. Durum makinesi ve bildirim akışı hataları: yanlış Dismiss/Show sırası, hız sınırının yanlış tüketilmesi, mode off iken kayıt, geç düzeltmede bildirim.
3. Eşzamanlılık: veri yarışı, kilitlenme (deadlock), goroutine sızıntısı, kapanışta takılma, kanal kapatma panikleri.
4. whatsmeow kullanımı: SendPresence zamanlaması, yeniden bağlanma, LoggedOut'ta cihaz silme, PairPhone akışı, LID→PN çözümü, IsFromMe/broadcast filtreleri.
5. Güvenlik: WebSocket auth (token karşılaştırma, Origin, yalnız loopback), api.json izinleri, log'larda telefon numarası.
6. Kaynak/performans: sınırsız büyüyen haritalar (ör. rate limiter, isim önbelleği, recentClosed), her olayda DB tam taraması.

Rapor biçimi: her bulgu için `ŞİDDET (kritik/önemli/küçük) | dosya:satır | sorun | somut hata senaryosu | önerilen düzeltme`.
Emin olmadığın bulguyu "olası" diye işaretle. En fazla 25 bulgu, en ciddiden başla. Uydurma bulgu yazma; her bulguyu kodu okuyarak doğrula.
