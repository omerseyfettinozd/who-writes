# Görev L — Windows bildirimlerinde güncelleme ve kaldırma

Yazacağın dizin: yalnızca `core/notify/` içindeki Windows dosyaları (`notify_windows*.go`, yeni `_windows.go` dosyaları ve testleri).
Bu görevde `go get` ile bağımlılık eklemene İZİN VAR (yalnızca bu iş için gerekenler). Diğer paketlere dokunma.

Sorun: `git.sr.ht/~jackmordaunt/go-toast/v2` toast'a Tag/Group veremiyor ve kaldıramıyor; bu yüzden aynı kişi için "yazıyor" ve
"yazıp sildi" bildirimleri üst üste yığılıyor (ARCHITECTURE §7 "tek key, güncelle/kaldır" kuralı Windows'ta bozuk).

Hedef: `Show(n)` aynı `n.Key` için önceki toast'ı **değiştirsin** (Tag = key'in kısa hash'i (≤64 karakter), Group = "whowrites"),
`Dismiss(key)` onu Eylem Merkezi'nden kaldırsın (`ToastNotificationManager.History.Remove(tag, group, appId)`).
typing türünde `ExpirationTime` = şimdi+30 sn; ghost'ta yok. Silent → `<audio silent="true"/>`. Metinler XML-escape edilmeli.

Yaklaşım (sırayla dene, ilk çalışanı seç ve DECISIONS.md'ye yaz):
1. `github.com/saltosystems/winrt-go` (+ `github.com/go-ole/go-ole`) ile saf Go WinRT: Windows.UI.Notifications ve Windows.Data.Xml.Dom için
   bağlamalar pakette yoksa `winrt-go-gen` aracıyla **yalnızca gereken sınıflar** için üret ve `core/notify/internal/winrt/` altına koy
   (bu alt dizine yazmana izin var). COM başlatma (RoInitialize MTA) ayrı, kilitli bir OS thread'inde (`runtime.LockOSThread`) yapılmalı.
2. Olmazsa: tek, kalıcı, gizli PowerShell süreci (`powershell -NoProfile -NonInteractive -Command -`, `CREATE_NO_WINDOW`) — stdin'den satır satır
   komut alan küçük bir döngü; Go tarafı komutları JSON → base64 olarak yollar (enjeksiyon olmasın), PowerShell WinRT tipleriyle toast gösterir/kaldırır.
   Süreç ölürse otomatik yeniden başlat.
- Her iki yolda AppUserModelID kaydı: `HKCU\Software\Classes\AppUserModelId\WhoWrites` (DisplayName "Who Writes", IconUri = verilen ikon yolu) —
  `golang.org/x/sys/windows/registry`.
- Toast XML'ini üreten fonksiyon **saf** olsun ve tüm platformlarda test edilebilsin (build tag'siz dosyada, ör. `toastxml.go`): başlık/gövde escape, silent, expiration.
## Doğrulama
`scripts/check-go.sh ./notify/...` TEMIZ (Windows derlemesi dahil). Gerçek Windows'ta çalıştırılamıyor; raporunda hangi yolu seçtiğini ve neden çalışacağını
kaynak referanslarıyla açıkla.
