[English](CONTRIBUTING.md) · Türkçe

# Katkı rehberi

Java Deep Lab'e katkı vermek istediğin için teşekkürler. Bu rehber; kurulumu, çalışma kurallarını, test
beklentisini ve yeni bir laboratuvar eklemeyi anlatır.

> Kısa kural: **İngilizce varsayılan, Türkçe birinci sınıf.** Ekrandaki metinler, teori ve mentor notları İngilizce ve Türkçe; sınıf,
> method, değişken, commit tipi ve kod yorumları İngilizce.

## İçindekiler

- [Davranış kuralları](#davranış-kuralları)
- [Nereden başlamalı?](#nereden-başlamalı)
- [Kurulum](#kurulum)
- [Branch ve commit kuralları](#branch-ve-commit-kuralları)
- [Test beklentisi](#test-beklentisi)
- [Pull request süreci](#pull-request-süreci)
- [Yeni laboratuvar ekleme](#yeni-laboratuvar-ekleme)
- [Kod kuralları](#kod-kuralları)

## Davranış kuralları

Bu proje [Contributor Covenant 2.1](CODE_OF_CONDUCT.md) kurallarını uygular. Katılarak bu kurallara uymayı kabul
etmiş olursun. Güvenlik açıklarını issue olarak **açma**; [SECURITY.md](SECURITY.tr.md) içindeki yolu izle.

## Nereden başlamalı?

- Yol haritası: [#32](https://github.com/unknown1fsh/java-deep-lab/issues/32) ve [docs/PRODUCT_ROADMAP.md](docs/tr/PRODUCT_ROADMAP.md)
- `good first issue` ve `help wanted` etiketli issue'lar
- Yeni bir lab fikrin varsa önce **Yeni laboratuvar önerisi** şablonuyla issue aç; kapsam netleşmeden kod yazma.

Büyük bir değişikliğe başlamadan önce issue'ya yorum yazarak üstlen. Böylece aynı işi iki kişi yapmaz.

## Kurulum

Ayrıntılı adımlar: [docs/LOCAL_SETUP.md](docs/LOCAL_SETUP.tr.md). Özet:

| Gereksinim | Sürüm |
|---|---|
| JDK | 25 (21 de desteklenir) |
| Node.js | 24 |
| PostgreSQL | 18, yerel kurulum (Docker gerekmez) |

```bash
# 1) Veritabanı: rol ve veritabanı javadeeplab / javadeeplab (backend/LOCAL_POSTGRES.md)
# 2) Backend
cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=education
# 3) Frontend
cd frontend && npm ci && npm run dev   # http://127.0.0.1:5173
```

Bağlantı ayarları `JDL_DB_*` ortam değişkenleriyle değiştirilir (`.env.example`). Gerçek parola, token veya
`.env` dosyası **asla** commit edilmez.

## Branch ve commit kuralları

- `main` her zaman yeşil ve yayınlanabilir kalır. Çalışmayı ayrı bir branch'te yap:
  `feat/<kısa-ad>`, `fix/<kısa-ad>`, `docs/<kısa-ad>`, `test/<kısa-ad>`, `ci/<kısa-ad>`.
- Commit mesajları [Conventional Commits](https://www.conventionalcommits.org/tr/v1.0.0/) biçiminde:

  ```text
  feat(trace): SSE akışına yeniden bağlanma ekle
  fix(frontend): SQL sekmesinde queryParameters çökmesini düzelt
  test(e2e): duplicate SKU rollback senaryosu
  ```

  Tipler: `feat`, `fix`, `docs`, `test`, `refactor`, `perf`, `ci`, `build`, `chore`.
- Her commit'te testler yeşil olmalı. İlgili issue'yu mesajda `Refs #12` ile an.
- Dosyaların mevcut satır sonunu (repo LF tutar) ve UTF-8 kodlamasını koru.

## Test beklentisi

Bir PR, değiştirdiği davranışı test eden kanıtla gelir. Aşağıdakilerin hepsi CI'da da çalışır:

```bash
cd backend  && ./mvnw verify           # unit + ArchUnit + Testcontainers (Docker gerekir) + trace contract
cd backend  && ./mvnw spotless:check   # Java format denetimi (düzeltme: spotless:apply)
cd frontend && npm run typecheck       # TypeScript
cd frontend && npm test                # Vitest (unit + trace contract)
cd frontend && npm run lint            # ESLint (0 hata beklenir; düzeltme: --fix)
cd frontend && npm run format:check    # Prettier (düzeltme: npm run format)
cd frontend && npm run e2e             # Playwright: gerçek backend + PostgreSQL
```

- **Hata düzeltmesi:** önce hatayı gösteren kırmızı bir test, sonra düzeltme.
- **Trace event'i değişiyorsa:** `TraceEvent`/`TraceSummary`, `frontend/src/types/trace.ts` ve fixture'lar aynı
  PR'da güncellenir. Adımlar: [contract/trace/README.md](contract/trace/README.md).
- **UI değişikliği:** PR açıklamasına ekran görüntüsü ekle.

## Pull request süreci

1. Branch'ini güncel `main` üzerine al ve testleri yerelde çalıştır.
2. PR şablonunu doldur: ne değişti, neden, nasıl test edildi.
3. CI'daki tüm job'lar (Backend JDK 25/21, Frontend, E2E) yeşil olmalı.
4. İnceleme yorumlarını yeni commit'lerle çöz; inceleme sürerken geçmişi yeniden yazma.

## Yeni laboratuvar ekleme

Bir laboratuvar, UI kodu yazmadan **JSON tanımıyla** eklenir. Backend `classpath:laboratories/labs/*.json`
dosyalarını okur ve frontend senaryo panelini, adımları ve parametreleri bu tanımdan çizer.

1. **Öneri:** "Yeni laboratuvar önerisi" şablonuyla issue aç (öğrenme hedefi, senaryolar, kabul kriterleri).
2. **Tanım:** `backend/src/main/resources/laboratories/labs/<lab-id>.json`. Örnek olarak
   [product-crud.json](backend/src/main/resources/laboratories/labs/product-crud.json) dosyasına bak. Her senaryo
   `kind` (HAPPY, BREAK, FIX, COMPARE), `teachingStep`, `parameters` ve `steps` (actor, method, path, body,
   expectStatus) içerir.
3. **Katalog:** modülü `backend/src/main/resources/laboratories/catalog.json` içine ekle.
4. **Veri:** lab'a özgü sentetik başlangıç verisi `backend/src/main/resources/laboratories/seed/` altında. Reset bu veriye döner. Gerçek veya
   kişisel veri kullanma.
5. **Backend kodu:** controller → service/impl → repository katmanlarına uy. Controller'da iş mantığı olmaz.
6. **Testler:** her senaryo için bir entegrasyon testi ve kritik akışlar için bir Playwright testi.
7. **Doküman:** [docs/LABORATORY_CATALOG.md](docs/LABORATORY_CATALOG.tr.md) içine senaryoları ekle.

## Backend çevirileri

İstek dili önce `?lang=` parametresinden, sonra `Accept-Language` başlığından seçilir. Varsayılan dil İngilizcedir.
Katalog katmanı `laboratories/catalog.<dil>.json`, lab katmanı `laboratories/labs/i18n/<lab-id>.<dil>.json` altında durur.
Katman, örneğin `{"/title": "Ürünler"}` biçiminde JSON Pointer anahtarlarını çevrilmiş metinlerle eşler.
Katman varsa tüm çevrilebilir alanları içermelidir. Adım yolları, istek gövdeleri ve beklenen durum kodları temel dosyadan gelir.

Yeni dil için katman dosyalarını ve `messages_<dil>.properties` dosyasını ekleyip dil çözümleyicisini ve lab yükleyicisini
güncelle. Trace açıklamaları ve eğitim notları `trace_messages*.properties` dosyalarındadır.
İngilizce içerik yazımı ve üretim çeviri katmanları #35 kapsamındadır.

## Kod kuralları

- Mevcut desenleri izle: [docs/DEVELOPMENT_GUIDELINES.md](docs/tr/DEVELOPMENT_GUIDELINES.md),
  [docs/ARCHITECTURE.md](docs/ARCHITECTURE.tr.md), [docs/FRONTEND_DESIGN_SYSTEM.md](docs/tr/FRONTEND_DESIGN_SYSTEM.md).
- Katman ayrımı ArchUnit testleriyle korunur. Bir kuralı gevşetmek gerekiyorsa gerekçesini PR'da yaz.
- Ekrandaki her event backend'in ürettiği gerçek bir gözlemdir. Doğrudan ölçülemeyen bir adımı `INFERRED` veya
  `SIMULATED` olarak işaretle; ölçülmemiş bir şeyi `OBSERVED` diye gösterme.

Katkın MIT lisansı altında yayınlanır ([LICENSE](LICENSE)).
