<p align="center">
  <img src="docs/images/banner.svg" alt="Java Deep Lab — Don't just write Java. Understand what happens underneath." width="100%">
</p>

<p align="center">
  <a href="https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <img alt="Java" src="https://img.shields.io/badge/Java-25%20%7C%2021-ED8B00?logo=openjdk&logoColor=white">
  <img alt="Spring Boot" src="https://img.shields.io/badge/Spring%20Boot-4.2-6DB33F?logo=springboot&logoColor=white">
  <img alt="PostgreSQL" src="https://img.shields.io/badge/PostgreSQL-18-4169E1?logo=postgresql&logoColor=white">
  <img alt="React" src="https://img.shields.io/badge/React-19-61DAFB?logo=react&logoColor=black">
  <img alt="TypeScript" src="https://img.shields.io/badge/TypeScript-5.9-3178C6?logo=typescript&logoColor=white">
  <img alt="Vite" src="https://img.shields.io/badge/Vite-8-646CFF?logo=vite&logoColor=white">
  <img alt="Tailwind" src="https://img.shields.io/badge/Tailwind-4-06B6D4?logo=tailwindcss&logoColor=white">
  <img alt="Docker" src="https://img.shields.io/badge/Docker-gerekmez-2496ED?logo=docker&logoColor=white">
  <a href="LICENSE"><img alt="License: MIT" src="https://img.shields.io/badge/License-MIT-yellow.svg"></a>
</p>

<p align="center">
  <b>Bir HTTP isteğinin Servlet Filter'dan PostgreSQL commit'ine kadar <i>gerçekten</i> nereden geçtiğini canlı izleten
  etkileşimli Java / Spring mühendislik laboratuvarı.</b>
</p>

<p align="center">
  <a href="#-hızlı-başlangıç">Hızlı başlangıç</a> ·
  <a href="#-nasıl-çalışır">Nasıl çalışır</a> ·
  <a href="#-product-crud-lab">Product CRUD Lab</a> ·
  <a href="#-yol-haritası">Yol haritası</a> ·
  <a href="docs/">Dokümanlar</a>
</p>

---

![Product CRUD Lab — PATCH isteğinin canlı execution graph'ı ve timeline'ı](docs/images/lab-patch-trace.png)

> **Yukarıdaki ekran bir animasyon değil.** `PATCH /api/v1/products/3` isteği gerçekten atıldı; graph'taki her düğüm,
> timeline'daki her satır backend'in o anda ürettiği bir gözlem. Service hiç `save()` çağırmadı — `UPDATE`'i Hibernate
> dirty checking ile `flush` sırasında kendisi üretti ve bunu `PostUpdate Product#3 dirty=[price, …]` satırında görüyorsun.

## 🤔 Neden var?

`@Transactional`'ı, `save()`'i, `SecurityFilterChain`'i yıllarca kullanırsın. Sonra bir mülakatta ya da gece 03:00'teki
bir production incident'ında şu sorular gelir:

| Soru | Java Deep Lab'da cevabı |
|---|---|
| Bu request hangi filtrelerden geçti, **nerede reddedildi**? | Security katmanında 17 event; 403'te controller'a hiç ulaşılmadığını graph gösterir |
| `UPDATE` neden `save()` çağırmadığım hâlde çalıştı? | Hibernate `PostUpdate` event'i + dirty alan listesi + `flush` anı |
| Transaction **ne zaman başladı**, neden rollback oldu? | `TX_BEGIN` → `TX_ROLLBACK` event'leri, sebep olan exception ile birlikte |
| Bu SQL'i kim, hangi thread'de, kaç ms'de çalıştırdı? | JDBC seviyesinde yakalanan SQL, maskelenmiş parametreler, süre, thread adı |
| Arayüz **varsayılan İngilizce**, tek tıkla Türkçe? | TopBar'daki EN/TR seçici; seçim hatırlanır, `?lang=tr` ile de doğrudan açılır |

Cevaplar **teoriden değil, gerçek çalışan koddan** gelir.

## ✨ Öne çıkanlar

- 🔬 **Learning Trace Engine** — filter, security, controller, AOP proxy, transaction, Hibernate event ve JDBC SQL'ini
  yakalayıp Server-Sent Events ile canlı akıtır.
- 🏷️ **Dürüst gözlem** — her event `OBSERVED`, `INFERRED` veya `SIMULATED` olarak etiketlenir. Doğrudan ölçülemeyen adım
  (ör. Bean Validation) ekranda *çıkarım* olarak, kesik çizgiyle görünür.
- 🧭 **Execution graph + timeline + player** — katmanlar yanar; adım adım ileri/geri, hız ayarı, filtre.
- 🗃️ **SQL konsolu** — her sorgu, transaction kimliği, parametreleri ve hatasıyla.
- 📖 **Kaynak · Mentor · Teori · Mülakat** panelleri — event'e tıkla, ilgili gerçek kaynak kod method'u vurgulu açılsın.
- 💥 **Kır → teşhis et → düzelt** — her lab happy-path'in yanında bilerek bozulan senaryolar içerir (409, 403, 401, rollback).
- 🔐 **Güvenli deney** — sentetik veri, maskelenen hassas parametreler, `prod` profilinde kapalı demo login.
- 🪶 **Local-first, düşük kaynak** — tek gereksinim yerel bir PostgreSQL. Docker gerekmez.

## 📸 Ekranlar

<table>
  <tr>
    <td width="50%">
      <img src="docs/images/home.png" alt="Ana sayfa: 35 modüllük laboratuvar kataloğu">
      <p align="center"><sub><b>Laboratuvar kataloğu</b> — 35 modül; hazır / kısmi / planlandı durumu dürüstçe gösterilir.</sub></p>
    </td>
    <td width="50%">
      <img src="docs/images/lab-rollback-sql.png" alt="Duplicate SKU senaryosu: constraint violation ve transaction rollback">
      <p align="center"><sub><b>Kır: Duplicate SKU</b> — INSERT veritabanında reddedilir, <code>ROLLBACK TX-1</code>, 409 ProblemDetail.</sub></p>
    </td>
  </tr>
</table>

## 🧠 Nasıl çalışır

```mermaid
flowchart LR
    B([Tarayıcı]) -->|:5173| V[Vite dev server]
    V -->|/api proxy| F

    subgraph SB["Spring Boot :8080"]
        direction LR
        F[TraceFilter] --> S[Security<br/>JWT · RBAC] --> D[DispatcherServlet] --> C[Controller]
        C --> P[Service<br/>@Transactional proxy] --> R[Repository] --> H[Hibernate] --> J[JDBC<br/>datasource-proxy]
        T{{Learning Trace Engine}}
        F -.event.-> T
        S -.event.-> T
        P -.event.-> T
        H -.event.-> T
        J -.event.-> T
    end

    J --> DB[(PostgreSQL 18<br/>:5432)]
    T ==>|SSE /api/v1/traces/stream| V
```

Bir senaryo çalıştırıldığında:

```mermaid
sequenceDiagram
    autonumber
    participant UI as Lab Workspace
    participant API as Spring Boot
    participant TE as Trace Engine
    participant DB as PostgreSQL

    UI->>API: SSE aboneliği (X-Lab-Session)
    UI->>API: PATCH /api/v1/products/3 (X-Lab-Scenario)
    API->>TE: HTTP_REQUEST · SECURITY · HANDLER
    API->>TE: TX_BEGIN (@Transactional proxy)
    API->>DB: SELECT … / UPDATE product …
    API->>TE: SQL (maskelenmiş parametreler) · ENTITY_EVENT (dirty alanlar)
    API->>DB: COMMIT
    API->>TE: TX_COMMIT · HTTP_RESPONSE
    TE-->>UI: event akışı (canlı)
    UI->>UI: graph yanar · timeline dolar · replay hazır
```

Her event `traceId`, `spanId`, thread adı, süre, katman, gerçek sınıf/method ve Türkçe açıklama taşır.
Ayrıntılar: [docs/LEARNING_TRACE_ENGINE.md](docs/LEARNING_TRACE_ENGINE.tr.md).

## 🧪 Product CRUD Lab

İlk dikey dilim, uçtan uca çalışıyor. **14 senaryo**, her biri gerçek HTTP istekleri atar:

| Senaryo | Tür | Görecekleriniz |
|---|---|---|
| Sayfalı listeleme + count query | ✅ happy | `SELECT … LIMIT` + `SELECT count(*)`, read-only TX |
| Ürün detayı + ETag | ✅ happy | 200 + `ETag`, read-only TX |
| Ürün oluştur | ✅ happy | 201, `INSERT`, commit, Hibernate `PostInsert` |
| PUT: tam güncelleme | ✅ happy | Tüm kolonları içeren `UPDATE` |
| **PATCH: kısmi güncelleme** | 🎓 learn | `save()` olmadan dirty checking ile `UPDATE`, değişen alanlar |
| Ürün sil | ✅ happy | 204, `DELETE`, commit |
| Login + JWT üretimi | ✅ happy | Token üretimi, security event'leri |
| Geçersiz istek | 💥 break | 400 ProblemDetail — controller'a ve TX'e hiç girilmez |
| **Duplicate SKU** | 💥 break | `INSERT` → constraint violation → **rollback** → 409 |
| **Stale version** | 💥 break | Optimistic locking: 409 `PRODUCT_VERSION_CONFLICT`, `UPDATE` yok |
| Yetkisiz silme | 💥 break | 403 — controller'a ulaşılmaz |
| Token olmadan istek | 💥 break | 401 — sadece servlet + security katmanları |
| İzin verilmeyen sıralama alanı | 💥 break | `sort` allowlist dışı → sorgu hiç çalışmadan 400 |
| Hatalı parola | 💥 break | 401 — mesaj "kullanıcı yok" ile aynı (user enumeration koruması) |

> İpucu: senaryoyu çalıştır (**Ctrl + Enter**), sonra **Replay** ile adım adım ilerle (Space oynat/duraklat, ← / → adım).
> Veriyi başlangıca döndürmek için **Reset**.

## 🚀 Hızlı başlangıç

**Gereksinimler:** JDK 25+ (JDK 21 de çalışır) · Node.js 24 · PostgreSQL 18 (yerel kurulum)

**1. Veritabanı** — PostgreSQL servisini başlat ([backend/LOCAL_POSTGRES.md](backend/LOCAL_POSTGRES.tr.md)), sonra bir kez:

```powershell
.\scripts\setup-db.ps1     # Git Bash / Linux / macOS: scripts/setup-db.sh
```

`postgres` parolasını ekrana basmadan sorar; `javadeeplab` rolünü ve veritabanını yoksa oluşturur, varsa dokunmaz.
Tabloları Flyway kendisi kurar. Bir şey çalışmazsa **ortam doktoru** nedenini ve çözümünü söyler:

```powershell
.\scripts\doctor.ps1       # scripts/doctor.sh — JDK, Node, PostgreSQL, giriş, 8080/5173, ortam değişkenleri
```

**2. Backend** — IntelliJ IDEA → `backend/` → run configuration **Backend (education)** → Run. Ya da:

```bash
cd backend
./mvnw spring-boot:run      # Windows: .\mvnw.cmd spring-boot:run
```

**3. Frontend** — VS Code → `frontend/` → Run and Debug → **Frontend: npm run dev**. Ya da:

```bash
cd frontend
npm ci
npm run dev
```

**4.** http://127.0.0.1:5173 → **İlk laboratuvar: Product CRUD Lab** 🎉

| Servis | Adres |
|---|---|
| Frontend | http://127.0.0.1:5173 |
| Backend | http://localhost:8080 |
| Swagger UI | http://localhost:8080/swagger-ui.html |
| Health | http://localhost:8080/actuator/health |
| PostgreSQL | `localhost:5432` · db/kullanıcı/parola `javadeeplab` (sadece yerel) |
| Demo kullanıcılar | `admin`, `manager`, `customer`, `auditor` — parola `DeepLab!2026` (sentetik) |

Ayrıntılı kurulum ve sorun giderme: [docs/LOCAL_SETUP.md](docs/LOCAL_SETUP.tr.md).

## 🧰 Teknoloji

| Katman | Teknoloji |
|---|---|
| Backend | Spring Boot 4.2 · Java 25 (21 uyumlu) · Spring Security (JWT, RBAC) · Spring Data JPA / Hibernate 7 · Flyway · MapStruct · Lombok · springdoc-openapi · Actuator / Micrometer · datasource-proxy |
| Veritabanı | PostgreSQL 18 |
| Frontend | React 19 · TypeScript · Vite 8 · Tailwind CSS 4 · TanStack Query · Zustand · React Flow · Recharts · Monaco (yerel) |
| Test | JUnit 5 · ArchUnit · Testcontainers · Vitest |

## 🗂️ Proje yapısı

```
java-deep-lab/
├── backend/                     Spring Boot uygulaması
│   └── src/main/java/com/javadeeplab/
│       ├── trace/               Learning Trace Engine (instrumentation, model, SSE)
│       ├── laboratory/          Lab kataloğu ve senaryo tanımları
│       ├── ecommerce/           Gerçek domain: ürün kataloğu
│       ├── identity/            JWT, kullanıcı/rol/izin, demo kullanıcılar
│       └── shared/              Ortak altyapı (ProblemDetail, audit, …)
├── frontend/                    React + Vite arayüzü
│   └── src/features/            home · module · lab (graph, timeline, SQL, inspector, …)
├── contract/trace/              Backend ↔ frontend trace sözleşmesi (fixture + enum)
├── scripts/                     setup-db ve doctor (PowerShell + bash), fixture üretimi
├── docs/                        Ürün, mimari, ADR, güvenlik, test stratejisi
└── docker-compose.yml           İleriki fazlar için isteğe bağlı servisler (Redis, Kafka, observability)
```

## 🗺️ Yol haritası

```mermaid
timeline
    title Java Deep Lab fazları
    Faz 0-1  : Planlama ve mimari
             : Foundation ve Product CRUD Lab ✅
    Faz 2    : Live Execution Engine (compare, export/import)
    Faz 3    : Java ve Spring temelleri (JVM, Concurrency, IoC, AOP)
    Faz 4    : Database ve hardcore transactions
    Faz 5-6  : Security engineering · Background ve caching
    Faz 7-8  : Distributed systems · Engineering excellence
    Faz 9-11 : Production academy (45 incident) · Learning experience · Release
```

| Modül grubu | Durum |
|---|---|
| CRUD (Product CRUD Lab) | ✅ Hazır |
| Spring MVC · Security · DTO & Mapping · Locking · Swagger | 🟡 Kısmi (CRUD lab trace'inde canlı) |
| Java Core · Collections · Modern Java · JVM & Memory · Concurrency | ⬜ Planlandı |
| Spring Core · AOP · JPA & Hibernate · Specifications · Transactions · SQL | ⬜ Planlandı |
| Scheduling · Async · Spring Batch · Redis · Kafka · WebFlux | ⬜ Planlandı |
| Design Patterns · Multi-Tenancy · Testing · Observability · Production Incidents | ⬜ Planlandı |
| Learning Paths · Interview Center · Code Playground · Personal Progress | ⬜ Planlandı |

Tam plan: [docs/PRODUCT_ROADMAP.md](docs/tr/PRODUCT_ROADMAP.md) · Senaryo kataloğu: [docs/LABORATORY_CATALOG.md](docs/LABORATORY_CATALOG.tr.md)

## ✅ Testler

```bash
cd backend && ./mvnw test        # unit + ArchUnit + Testcontainers entegrasyon (Docker gerekir)
cd backend && ./mvnw test -Plocal-db  # Docker'sız: yerel javadeeplab_test veritabanıyla (setup-db.sh bir kez)
cd backend && ./mvnw spotless:check   # Java format denetimi (Spotless + palantir-java-format)
cd frontend && npm test          # Vitest
cd frontend && npm run lint      # ESLint (typescript-eslint, react-hooks, jsx-a11y)
cd frontend && npm run format:check  # Prettier
cd frontend && npm run typecheck # TypeScript
cd frontend && npm run e2e       # Playwright: gerçek backend + PostgreSQL ile uçtan uca akış
```

> Uygulamayı çalıştırmak için Docker gerekmez. Docker olmadan backend testlerini de çalıştırabilirsin:
> `scripts/setup-db.sh` (ya da `.ps1`) bir kez çalıştırdıktan sonra `./mvnw test -Plocal-db` aynı testleri
> yerel PostgreSQL'deki `javadeeplab_test` veritabanında çalıştırır — bu veritabanı her test çalışmasında
> sıfırlanır, geliştirme veritabanına (`javadeeplab`) asla dokunulmaz.

## 📚 Dokümanlar

[İngilizce ve Türkçe doküman dizini](docs/README.md)

| | |
|---|---|
| Ürün | [Vizyon](docs/tr/PRODUCT_VISION.md) · [PRD](docs/tr/PRD.md) · [Yol haritası](docs/tr/PRODUCT_ROADMAP.md) · [Backlog](docs/tr/BACKLOG.md) |
| Mimari | [Mimari](docs/ARCHITECTURE.tr.md) · [ADR'ler](docs/tr/ARCHITECTURE_DECISIONS.md) · [Learning Trace Engine](docs/LEARNING_TRACE_ENGINE.tr.md) |
| Veri | [Veritabanı tasarımı](docs/tr/DATABASE_DESIGN.md) · [ERD](docs/tr/ERD.md) |
| Geliştirme | [Yerel kurulum](docs/LOCAL_SETUP.tr.md) · [API kuralları](docs/tr/API_GUIDELINES.md) · [Geliştirme kuralları](docs/tr/DEVELOPMENT_GUIDELINES.md) · [Test stratejisi](docs/tr/TEST_STRATEGY.md) |
| Güvenlik | [Güvenlik mimarisi](docs/tr/SECURITY_ARCHITECTURE.md) |
| İçerik | [Lab kataloğu](docs/LABORATORY_CATALOG.tr.md) · [Öğrenme yolları](docs/tr/LEARNING_PATHS.md) · [Mülakat müfredatı](docs/tr/INTERVIEW_CURRICULUM.md) · [Incident kataloğu](docs/tr/PRODUCTION_INCIDENT_CATALOG.md) · [Tasarım sistemi](docs/tr/FRONTEND_DESIGN_SYSTEM.md) |

## 🧭 İlkeler

1. **Gerçek gözlem > güzel animasyon.** Gözlenen ile çıkarılan asla karıştırılmaz.
2. **Önce bir dikey dilim tamamen çalışsın**, sonra aynı altyapı genişlesin.
3. **Dürüst ilerleme.** Planlanan özellik "planlandı" görünür; sahte başarı mesajı yoktur.
4. **Local-first, düşük kaynak.** Temel lab'lar yalnızca PostgreSQL ile çalışır.
5. **İngilizce varsayılan, Türkçe birinci sınıf.**
6. **Güvenli deney.** Bilerek bozulan senaryolar sentetik veriyle, izole çalışır.

## 🤝 Katkı

Katkılar açık! Başlamadan önce [CONTRIBUTING.md](CONTRIBUTING.tr.md) dosyasını oku: kurulum, Conventional Commits,
test beklentisi ve **JSON ile yeni laboratuvar ekleme** rehberi orada. Yeni issue açarken hata, özellik veya yeni lab
şablonunu seç. Topluluk [davranış kurallarına](CODE_OF_CONDUCT.md) uyar; güvenlik açıkları için
[SECURITY.md](SECURITY.tr.md).

## 📄 Lisans

[MIT](LICENSE) © 2026 unknown1fsh ve Java Deep Lab katkıcıları.

---

<p align="center"><sub>Senior Java geliştiricileri için — bilgini tazele, derinleştir, Lead/Architect mülakatlarına ve
gece 03:00 incident'larına hazırlan. ☕</sub></p>
