## Ortak bağlam (her görev için geçerli)
- Depo: /home/chaple/Belgeler/who-writes. Önce `AGENTS.md`, `docs/ARCHITECTURE.md` ve `core/model/model.go` dosyalarını oku.
- Go modülü: `core/` (github.com/omerseyfettinozd/who-writes/core). Ortak tipler `core/model` içinde; **bunları değiştirme**, kendi paketinde kullan.
  Bir tipe ihtiyaç duyarsan kendi paketinde tanımla ve raporda belirt.
- `go.mod`/`go.sum` dosyalarına dokunma (bağımlılıklar zaten ekli: whatsmeow, modernc.org/sqlite, coder/websocket, fyne systray, godbus, go-toast/v2, oklog/ulid/v2).
  Eksik bağımlılık gerekiyorsa EKLEME, raporda belirt.
- Diğer ajanlar aynı anda başka paketlerde çalışıyor; yalnızca sana verilen dizine yaz.
- Kütüphane API'sinden emin değilsen tahmin etme: kaynağı oku (`$HOME/go/pkg/mod/...`, `go doc`).
- Bitirmeden önce depo kökünden çalıştır: `scripts/check-go.sh ./<paket>/...` (gofmt, vet, -race test, linux/windows/android derleme).
  `SONUC: TEMIZ` görene kadar düzelt. `go` PATH'te hazır; komutların başına ortam değişkeni (GOOS=… vb.) EKLEME, betik bunu yapıyor.
- Sandbox içinde çalışıyorsun; gerekli komutları çalıştırabilirsin. Depo dışına yazma (Go/Gradle önbellekleri hariç), git commit yapma.
- Hedef dizinde önceki bir ajandan kalan yarım kod olabilir: önce incele, iyiyse üzerine devam et, kötüyse düzelt.
