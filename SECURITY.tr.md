[English](SECURITY.md) · Türkçe

# Güvenlik politikası

## Desteklenen sürümler

Java Deep Lab bir eğitim projesidir. Güvenlik düzeltmeleri yalnızca `main` dalına ve en son sürüme yapılır.

| Sürüm | Destek |
|---|---|
| `main` / en son sürüm | ✅ |
| Eski sürümler | ❌ |

## Bir güvenlik açığı bildirmek

**Güvenlik açıklarını herkese açık issue, tartışma veya PR olarak bildirme.**

GitHub'ın özel bildirim kanalını kullan:

1. Repo sayfasında **Security** sekmesini aç.
2. **Report a vulnerability** düğmesine bas.
3. Açığı, etkisini ve yeniden üretme adımlarını yaz. Bir kavram kanıtı (proof of concept) varsa ekle.

Bildirim yalnızca proje sahibine görünür.

### Ne bekleyebilirsin?

| Adım | Hedef süre |
|---|---|
| Bildirimin alındığının teyidi | 3 iş günü |
| İlk değerlendirme ve önem derecesi | 7 iş günü |
| Düzeltme veya azaltma planı | Önem derecesine göre |

Düzeltme yayınlanınca, istersen adınla teşekkür edilerek bir GitHub Security Advisory yayımlanır.

## Kapsam

Kapsamda:

- Backend API: kimlik doğrulama (JWT), yetkilendirme, girdi doğrulama, SQL injection
- Trace motoru: token, parola veya kişisel verinin trace/export içinde maskelenmeden görünmesi
- Frontend: XSS, güvensiz içerik çizimi
- Bağımlılıklardaki bilinen açıklar

Kapsam dışı:

- `education` profilindeki **bilerek zayıf** demo hesaplar ve demo-login. Bunlar yalnızca yerel öğrenme
  ortamı içindir; production profilinde kapalıdır.
- Laboratuvarlarda öğretim amacıyla **kasıtlı olarak** gösterilen hatalı davranışlar (ör. "kır" senaryoları).
- Kullanıcının kendi makinesine fiziksel veya yönetici erişimi gerektiren saldırılar.

## Güvenli kullanım notları

- `.env`, gerçek parola ve `LAB_JWT_SECRET` değerini commit etme; `.env.example` yalnızca yer tutucu içerir.
- Uygulamayı internete açık bir sunucuda `education` profiliyle çalıştırma.
