[English](DEPLOYMENT.md) · Türkçe

# Yayına alma (herkese açık demo)

Herkese açık demo Heroku'da **tek dyno ve tek PostgreSQL veritabanı** olarak çalışır. Frontend, Spring Boot jar'ının içine derlenir; tarayıcı tek bir adresle konuşur. CORS gerekmez; Server-Sent Events ve WebSocket kanalı CSP'nin `connect-src 'self'` kuralının içinde kalır.

| Parça | Nedir |
| --- | --- |
| İmaj | Repo kökündeki `Dockerfile` (Heroku, build context olarak Dockerfile'ın klasörünü kullanır); Heroku bunu `heroku.yml` ile derler (container stack). Yerel geliştirme Docker gerektirmez. |
| Profil | `public-demo` ([SECURITY.tr.md](../SECURITY.tr.md#herkese-açık-demo)): trace izolasyonu, istek sınırları, zamanlı veri sıfırlama. |
| Veritabanı | Heroku Postgres. `DATABASE_URL` açılışta JDBC ayarlarına çevrilir (`DatabaseUrlEnvironmentPostProcessor`, TLS zorunlu). |
| Port | Heroku `PORT` değişkenini verir; `application.yml` onu okur. |
| Bellek | `-Xmx256m -XX:+UseSerialGC`: sabit heap; Heroku'da RAM yüzdesi 512 MB kotayı aştı (R14). |

## Maliyet

| Kaynak | Plan | Aylık tavan |
| --- | --- | --- |
| Dyno | Basic (uyumaz, özel alan adı, otomatik TLS) | 7 $ |
| Veritabanı | Heroku Postgres Essential-0 | 5 $ |
| **Toplam** | | **12 $** |

Heroku her kaynağı saniye bazında, aylık tavanla ücretlendirir; trafik faturayı artırmaz, yalnızca kaynak eklemek veya ölçeklemek artırır. GitHub Student Developer Pack kredisi (ayda 13 $) bunu karşılar. Bu kurulumun kuralları:

- Başka eklenti eklenmez, dyno ölçeklenmez: üçüncü taraf eklentiler öğrenci kredisinden karşılanmaz.
- Eco planı seçilmez: boşta uyur, ilk ziyaretçi soğuk açılışı bekler.

## Tek seferlik kurulum

[Heroku CLI](https://devcenter.heroku.com/articles/heroku-cli) ile giriş yapılmış olarak çalıştırın. `APP` Heroku uygulamasının adıdır.

```bash
heroku apps:create APP --region eu
heroku stack:set container -a APP
heroku addons:create heroku-postgresql:essential-0 -a APP
heroku config:set -a APP \
  LAB_JWT_SECRET="$(openssl rand -base64 48)" \
  LAB_CORS_ALLOWED_ORIGINS=https://javadeeplab.dev \
  LAB_DEMO_PASSWORD="<README'de gösterilen demo parolası>"
heroku ps:type web=basic -a APP
```

Özel alan adı:

```bash
heroku domains:add javadeeplab.dev -a APP   # DNS hedefini yazdırır
heroku certs:auto:enable -a APP              # otomatik TLS (ACM)
```

DNS sağlayıcısında kök alan adı `javadeeplab.dev`'i, yazdırılan DNS hedefine bir `ANAME`/`ALIAS` kaydıyla yönlendirin (kök alan adı `CNAME` taşıyamaz). `.dev` HSTS önyüklemelidir: tarayıcılar onu yalnızca HTTPS ile açar; DNS çözülünce sertifikayı ACM verir.

## Sürekli dağıtım

`.github/workflows/ci.yml` içindeki `Deploy to Heroku` işi, `main` dalında dağıtım imajı işi dahil diğer tüm kontroller yeşil olunca çalışır. Commit'i Heroku'ya gönderir, `/actuator/health` yanıt verene kadar bekler, sonra demoya karşı canlı duman testini (`frontend/e2e-live`) çalıştırır. Gereken depo ayarları:

| Tür | Ad | Değer |
| --- | --- | --- |
| Secret | `HEROKU_API_KEY` | `heroku authorizations:create -d "GitHub Actions deploy"` |
| Variable | `HEROKU_APP_NAME` | Heroku uygulamasının adı |
| Variable | `DEMO_URL` | `https://javadeeplab.dev` |

Bunlar yoksa iş dağıtımı atlar; fork'lar yeşil kalır.

## Kontroller

- **CI'da, her pull request'te:** dağıtım imajı derlenir, 512 MB'lık bir konteynerde yalnızca `DATABASE_URL` ve `PORT` ile başlatılır, canlı duman testi ona karşı çalışır ve OWASP ZAP onu tarar.
- **Elle canlı duman testi:** `cd frontend && E2E_BASE_URL=https://javadeeplab.dev npx playwright test -c playwright.live.config.ts`. Yakalanmamış hatada ve herhangi bir CSP ihlalinde kırılır.
- **Geri alma:** `heroku releases -a APP`, ardından `heroku releases:rollback vNN -a APP`.

## Ölçümler

| Ölçüm | Değer | Nerede |
| --- | --- | --- |
| Açılış (frontend'li jar, `public-demo`, `DATABASE_URL`) | 7–9 sn | yerel, JDK 21 |
| Bir senaryodan sonra bellek, 300 MB heap | yaklaşık 360 MB çalışma kümesi | yerel |
| Basic dyno'da açılış | 11–14 sn (Spring), süreç başladıktan yaklaşık 12 sn sonra hazır | Heroku, 2026-12-23 |
| Basic dyno'da bellek, 256 MB heap | boşta 362 MB, canlı duman testinden sonra 381 MB, kota 512 MB | Heroku `log-runtime-metrics` |
