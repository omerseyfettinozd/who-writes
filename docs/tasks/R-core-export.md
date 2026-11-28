# Görev R — core: dışa aktarma boyutu

Yazacağın dizin: yalnız `core/`. `app/`'a dokunma (başka ajan çalışıyor).
`data.export` JSON çıktısı 1000 üyeli bir grup yüzünden 2,4 MB (CSV 2 kB). JSON şu anda tüm rehberi/üyeleri içeriyor olmalı.
- JSON yalnızca **oturumları** ve bu oturumlarda **geçen** kişi/grupların özetini (id, title, isGroup) içersin; kuralları ve ayarları da ekle (küçük).
  Rehberdeki hiç oturumu olmayan kişileri ve grup üye listelerini dahil etme.
- CSV ile JSON aynı oturum kümesini içersin (test et).
- Dışa aktarılan dosyada kendi hesabının numarası olmasın.
`scripts/check-go.sh ./...` → `SONUC: TEMIZ`. Kısa rapor.
