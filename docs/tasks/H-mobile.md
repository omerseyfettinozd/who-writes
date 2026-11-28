# Görev H — core/mobile (gomobile köprüsü) ve AAR derleme betiği

Yazacağın dizinler: `core/mobile/`, `scripts/build-android-core.sh`.
gomobile bind kısıtları: dışa açık API yalnızca temel tipler (string, int64, bool, []byte) ve arayüzler.

```go
package wwmobile   // dizin core/mobile
type EventSink interface { OnEvent(json string) }          // Kotlin uygular; status/session/pair olayları ve notify.show/notify.dismiss
type Logger interface { Log(level string, msg string) }    // opsiyonel
func Start(dataDir string, sink EventSink, version string) error  // service.New(Options{Platform:"android", Notifier: notify.NewCallback(...)}) + Run (goroutine)
func Stop()
func Call(requestJSON string) string                        // api.Router.Handle; servis yoksa JSON-RPC hata
func IsRunning() bool
func NetworkChanged()                                       // wa Reconnect tetikler
func SetLogger(l Logger)
```
- Olaylar: service.Subscribe'dan gelenler + notifier callback'leri, hepsi JSON-RPC bildirimi zarfında (`{"jsonrpc":"2.0","method":…,"params":…}`) tek EventSink'e.
- Start iki kez çağrılırsa ikinci çağrı no-op. Panikler yakalanıp loglanır, süreci düşürmez.
- Android'de time.Local doğru olmayabilir: `Start`'a ek `SetTimeZone(name string)` fonksiyonu ekle; Kotlin `TimeZone.getDefault().id` verir, `time.LoadLocation` ile Location ayarla
  (tzdata için `import _ "time/tzdata"`).
- `scripts/build-android-core.sh`: `go install golang.org/x/mobile/cmd/gomobile@latest && gomobile init` (gerekirse), sonra
  `gomobile bind -target=android/arm64,android/arm -androidapi 26 -javapkg io.whowrites.core -o app/androidApp/libs/wwcore.aar ./mobile`
  (ANDROID_HOME, ANDROID_NDK_HOME=$ANDROID_HOME/ndk/28.2.13676358). golang.org/x/mobile bağımlılığı gerekiyorsa betik `go get golang.org/x/mobile/bind` yapar (bu görevde go.mod değişikliğine İZİN VAR, yalnızca x/mobile için).
- Birim testi: Call ile `status.get` (servis başlamadan → hata zarfı), JSON zarf doğruluğu.
## Doğrulama
`scripts/check-go.sh ./mobile/...` TEMIZ ve `scripts/build-android-core.sh` ile `app/androidApp/libs/wwcore.aar` üretildi (boyutunu raporla).
