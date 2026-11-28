# Görev S — Arayüz son cila (cihaz QA turu 3)

Yazacağın dizin: yalnız `app/`. `core/`'a dokunma (başka ajan çalışıyor). Tasarım: `docs/DESIGN.md` v2.2 (Sütlü Kahve) + v2.1.

1. **İptal hata sanılıyor (öncelikli):** Uygulama açılırken Sohbetler'de "Çekirdeğe bağlanılamadı / s52 was cancelled" şeridi çıkıyor. ViewModel'lerdeki
   `catch (e: Exception)` / `runCatching` blokları (≈46 yer) coroutine iptalini (`kotlinx.coroutines.CancellationException`) yutup hata durumuna çeviriyor.
   Tek bir yardımcı yaz (ör. `suspend inline fun <T> safeCall(block): Result<T>` iptali yeniden fırlatan) ve TÜM ViewModel'lerde kullan; iptal asla UI hatası olmasın.
   Çekirdek yeniden bağlanınca/başarılı ilk çağrıda hata şeridi otomatik kalksın. Ham İngilizce hata metinleri kullanıcıya gösterilmesin: RpcException kodlarına
   göre Türkçe metin ("Çekirdeğe bağlanılamadı", "WhatsApp hatası", "Geçersiz istek"), ayrıntı yalnız log'da. Bunu test et (iptal edilen yükleme → hata yok).
2. **Grup adı kesiliyor:** grup alt sayfası ve grup detayı başlığında uzun ad "…ERK…" diye kesiliyor → başlıkta `maxLines = 3`, gerekirse yazı boyutu 20→18sp otomatik küçülsün; üç nokta yalnız 3 satırı aşınca.
3. **VIP etiketi kesik:** kişi detayında "VIP — sessiz saatlerde de bildir" → "VIP: sessiz saatlerde de bildirim" ve 2 satıra sarılabilsin.
4. **Snackbar okunmuyor:** "Yeniden bağlanılıyor…" koyu zeminde koyu metin; Snackbar rengini temaya bağla (zemin Espresso #2B1D14, metin #FFF6EC, eylem rengi #E9D3B4),
   alt gezinmenin üstünde dursun ve durum hapını örtmesin.
5. **Geçmiş kartları:** kişi/grup detayı geçmişinde balon kartlar tam genişlik (0.86 kuralı yerine `fillMaxWidth()`), saat sağ üstte sabit yuvada (liste satırlarıyla aynı).
6. **Sayı rozeti:** Sohbetler satırındaki çıplak "3" → "3 oturum" (tr/en çoğul), `contentDescription` ile.
7. **"Rehberde kayıtlı değil" işareti** her yerde aynı küçük pill (kişi başlığı, üye listesi, Sohbetler alt satırı, sheet): numara ayrı metin, işaret ayrı pill.
8. Akış çip satırı yatay kaydırılıyor; "Gruplar" çipinin varlığı belli olsun diye satırın sağ kenarına 24dp solma (fade) ekle.
## Doğrulama
`cd app && ./gradlew --console=plain :shared:desktopTest :desktopApp:compileKotlin :desktopApp:test :androidApp:assembleDebug :androidApp:lintDebug` başarılı.
