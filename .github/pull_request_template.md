## Ne değişti?

<!-- Kısa özet. İlgili issue: Refs #<no> -->

Refs #

## Neden?

<!-- Hangi problemi çözüyor, hangi öğrenme hedefine hizmet ediyor? -->

## Nasıl test edildi?

<!-- Çalıştırdığın komutlar ve sonuçları. UI değişikliğinde ekran görüntüsü ekle. -->

- [ ] `cd backend && ./mvnw verify`
- [ ] `cd frontend && npm run typecheck && npm test`
- [ ] `cd frontend && npm run e2e` (akışı etkileyen değişikliklerde)
- [ ] Hata düzeltmesiyse: düzeltmeden önce kırmızı olan bir test eklendi

## Kontrol listesi

- [ ] Issue'daki kabul kriterlerinin hepsi karşılandı
- [ ] Mevcut iş mantığı korundu; kapsam dışı değişiklik yok
- [ ] Katman ayrımına uyuldu (controller'da iş mantığı yok)
- [ ] Trace event'i değiştiyse: Java, TypeScript ve `contract/trace` fixture'ları birlikte güncellendi
- [ ] Ekran metinleri Türkçe, kod İngilizce
- [ ] Satır sonu (LF) ve UTF-8 korundu
- [ ] Secret, `.env` veya kişisel veri eklenmedi
- [ ] Gerekiyorsa doküman güncellendi (README, `docs/`)

## Ekran görüntüsü / trace

<!-- UI veya trace değişikliği varsa önce/sonra görüntüsü ya da export edilmiş trace JSON'u -->
