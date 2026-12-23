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

## Herkese açık demo

İnternete açık bir demo yalnızca `public-demo` profiliyle çalışır (`--spring.profiles.active=public-demo`). Bu profildeki zayıflıklar kapsam içindedir.

| Koruma | Ayar |
| --- | --- |
| Yalnızca sentetik demo kullanıcıları var (`admin`, `manager`, `customer`, `auditor`, `locked.user`); gerçek hesap yok | `lab.security.demo.*` |
| Ziyaretçi lab verisini sıfırlayamaz. Sıfırlanabilen her lab 15 dakikada bir başlangıç verisine döner | `lab.public-demo.data-reset-interval`, `LAB_DEMO_RESET_INTERVAL` |
| Trace izolasyonu: ziyaretçi yalnızca kendi `X-Lab-Session` trace'lerini okur (sekme başına 128 bit rastgele kimlik). Ortak kanallar (`all`, `anonymous`) ve 24 karakterden kısa kimlikler reddedilir. Başka oturumun trace'i, olmayan bir trace gibi 404 döner. Export dosyası session kimliği olmadan iner, arayüz kimliğin yalnızca ilk karakterlerini gösterir. Trace deposu 200 trace'i 10 dakika tutar; replay tamponları en son 200 oturum için tutulur | `lab.trace.session-isolation`, `lab.trace.max-traces`, `lab.trace.retention` |
| `/api/**` için istemci IP'si (120/dk) ve lab oturumu (120/dk) başına istek sınırı; parola ile giriş IP başına 5/dk. Aşan istek `Retry-After` ile `429` alır | `lab.public-demo.rate-limit.*` |
| Sel ve dağıtık saldırılara karşı koruma modu: tüm site bir dakikada 3.000'den fazla istek, 300 `429` yanıtı, 25 sınırlanmış IP ya da 60 başarısız giriş görürse `/actuator/health` dışındaki her istek `Retry-After` ile `503` alır (tarayıcıya bakım sayfası, API'ye `PROTECTION_MODE` problemi). Sınırı aşan son dakikadan 10 dakika sonra kendiliğinden açılır; tetiklenince uyarı loglar | `lab.public-demo.shield.*` |
| 16 KiB'den büyük istek gövdesi `413` alır | `lab.public-demo.max-request-bytes` |
| Swagger UI ve OpenAPI dokümanı kapalı; Actuator yalnızca ayrıntısız `health` gösterir | `springdoc.*`, `management.*` |
| Güvenlik başlıkları: `Content-Security-Policy`, HTTPS'te `Strict-Transport-Security`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` | `lab.security.content-security-policy` |

Ters proxy arkasında profil `X-Forwarded-For` ve `X-Forwarded-Proto` başlıklarına yalnızca iç ağ proxy adreslerinden gelirse güvenir (`server.forward-headers-strategy=native`). Tomcat tüm özel ve loopback adresleri iç proxy sayar; aynı ağda başka makineler varsa proxy aralığını `SERVER_TOMCAT_REMOTEIP_INTERNALPROXIES` ile sabitle ve ingress'in `X-Forwarded-For` başlığını ezmesini sağla. İstek sınırları her sunucu örneğinin belleğinde tutulur. CI bu profile karşı OWASP ZAP baseline taraması çalıştırır ve yüksek riskli bir uyarıda başarısız olur.
