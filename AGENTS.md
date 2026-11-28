# Ajanlar için çalışma kuralları

Bu depoda kodu ajanlar yazar, yönetici (Claude) denetler. Her görevde şunlara uy:

1. **Önce oku:** `docs/ARCHITECTURE.md` (sistem sözleşmesi) ve arayüz işindeysen `docs/DESIGN.md`. Bunlarla çelişen kod yazma.
   Belgede eksik bir karar gerekiyorsa en makul seçimi yap ve `docs/DECISIONS.md` dosyasına tarihli tek satır ekle.
2. **Yalnızca görevde adı geçen dizinlere yaz.** Başka dizinlere, belgelere (DECISIONS.md hariç) dokunma.
3. **Go:** Go 1.27, `CGO_ENABLED=0` ile derlenebilmeli, `gofmt`'li, `go vet` temiz. Paket başına `_test.go`.
   Saat ve zamanlayıcılar enjekte edilir; testlerde `time.Sleep` yok. Hata sarmalama `fmt.Errorf("...: %w", err)`.
   Global durum yok; bağımlılıklar yapıcıya parametre. Loglama `log/slog`.
   Go ikilisi: `$HOME/.local/go/bin/go` (PATH'e ekle: `export PATH=$HOME/.local/go/bin:$HOME/go/bin:$PATH`).
4. **Kotlin:** Kotlin 2.4.21, Compose Multiplatform 1.12.2, AGP 9.5.3, Gradle wrapper 9.9.3, JDK toolchain 21.
   Durum `StateFlow` + ViewModel; Composable'lar durumsuz (state hoisting). Renk/ölçü sabitleri yalnızca tema dosyasından.
   Metinler Compose Resources `strings.xml` (tr varsayılan, en).
5. **Sahte uygulama yok:** "TODO", boş gövde, sabit örnek veri ile ekran doldurma yasak. Bir şey yapılamıyorsa
   açıkça hata döndür ve raporunda yaz.
6. **Bitirirken** şu biçimde kısa rapor ver: değişen dosyalar, çalıştırdığın komutlar ve sonuçları, bilinen eksikler.
   Derleme/test komutunu çalıştıramadıysan bunu açıkça söyle; "geçti" deme.
7. Git commit yapma; yönetici denetleyip commit atar.
