[English](ARCHITECTURE.md) · Türkçe

# Architecture

Ana uygulama **Layered Modular Monolith**, **package-by-feature**. Diğer mimari stiller (Hexagonal, CQRS, Event Sourcing,
Microservices…) ana uygulamaya karıştırılmaz; ayrı laboratuvarlarda (`laboratories/`) öğretilir. Kararlar: [ARCHITECTURE_DECISIONS.md](tr/ARCHITECTURE_DECISIONS.md).

## 1. System Context

```mermaid
flowchart LR
  dev([Senior Java Developer]) -->|browser| fe[JAVA DEEP LAB Frontend<br/>React + Vite]
  dev -->|Swagger UI| be
  fe -->|REST /api/v1 + JWT| be[JAVA DEEP LAB Backend<br/>Spring Boot 4.2]
  fe -->|SSE /api/v1/traces/stream| be
  be --> pg[(PostgreSQL)]
  be -.optional profile.-> redis[(Redis)]
  be -.optional profile.-> kafka[[Kafka]]
  be -.optional profile.-> otel[OTel Collector → Jaeger / Prometheus / Grafana]
```

## 2. Container Diagram

```mermaid
flowchart TB
  subgraph Browser
    ui[React SPA<br/>Lab Workspace, Execution Graph, Timeline,<br/>SQL Console, Data Inspector, Monaco Source]
  end
  subgraph JVM["Backend JVM (Java 25 target / 21 compatible)"]
    api[REST controllers]
    trace[Learning Trace Engine]
    mods[Domain modules<br/>ecommerce.product, identity, laboratory]
    shared[shared: exception, audit, config, web]
  end
  ui -->|HTTP + X-Lab-Session| api
  trace -->|SSE| ui
  api --> mods
  mods --> db[(PostgreSQL<br/>Flyway managed)]
  trace -. observes .- api
  trace -. observes .- mods
  trace -. observes JDBC .- db
```

## 3. Backend package yapısı

```
com.javadeeplab
├── JavaDeepLabApplication
├── shared/            # kontrollü ortak altyapı (business logic YOK)
│   ├── config/        # OpenAPI, JPA auditing, properties
│   ├── entity/        # BaseEntity (id, version, audit alanları)
│   ├── exception/     # ErrorCode, BusinessException, GlobalExceptionHandler (RFC 9457)
│   └── web/           # API sabitleri, header isimleri
├── trace/             # Learning Trace Engine (çekirdek mimari bileşen)
│   ├── model/         # TraceEvent, EventType, Layer, ObservationType, TraceStatus
│   ├── context/       # TraceContext, TraceContextHolder (ThreadLocal, sınırları dokümante)
│   ├── service/       # TraceRecorder, TraceStore, TraceStreamService
│   ├── instrumentation/ # Filter, HandlerInterceptor, Aspect, TransactionExecutionListener,
│   │                  # JDBC proxy listener, Hibernate event listener, Body advices, Security observation
│   ├── controller/    # SSE stream, trace query/export
│   └── config/
├── identity/          # User, Role, Permission, JWT login (Phase 1 temel)
├── ecommerce/product/ # İlk dikey dilim: Category, Product CRUD
└── laboratory/        # Laboratuvar içerik modeli, kaynak kod servisi, reset
```

Her feature modülü sadece ihtiyaç duyduğu alt package'ları açar: `controller`, `service`, `service.impl`, `repository`,
`entity`, `dto.request`, `dto.response`, `mapper`, `exception`, `config`…

## 4. Katman kuralları (ArchUnit ile doğrulanır)

| Kural | Test |
|---|---|
| Controller → Repository erişimi yok | `controllersMustNotAccessRepositories` |
| Controller public method'ları `@Entity` dönmez | `controllersMustNotExposeEntities` |
| `service.impl` sadece `service` interface'i üzerinden kullanılır | `serviceImplsAreNotUsedDirectly` |
| `shared` başka feature modüllerine bağımlı değil | `sharedDoesNotDependOnFeatures` |
| Modüller arası döngü yok | `noCyclesBetweenModules` |

## 5. Request Lifecycle (dikey dilimde gerçekten gözlemlenen)

```mermaid
sequenceDiagram
  autonumber
  participant B as Browser
  participant F as TraceFilter (Servlet Filter)
  participant S as Spring Security FilterChain
  participant D as DispatcherServlet / HandlerInterceptor
  participant C as ProductController
  participant M as ProductMapper (MapStruct)
  participant P as ProductService proxy (AOP + TX)
  participant T as JpaTransactionManager
  participant R as ProductRepository proxy
  participant H as Hibernate / JDBC (datasource-proxy)
  participant DB as PostgreSQL
  B->>F: POST /api/v1/products (X-Lab-Session)
  F->>S: chain.doFilter
  S->>S: BearerTokenAuthenticationFilter → AuthorizationFilter
  S->>D: authorized
  D->>C: HandlerMapping resolved → invoke
  C->>P: create(request)
  P->>T: begin (TransactionExecutionListener)
  P->>M: toEntity(request)
  P->>R: save(entity)
  R->>H: persist → flush on commit
  H->>DB: INSERT ... (observed SQL + params + duration)
  T->>DB: COMMIT
  P-->>C: ProductResponse
  C-->>F: ResponseBodyAdvice (Jackson serialization)
  F-->>B: 201 Created + X-Trace-Id
```

Bu diyagram **ideal akıştır**; gerçek bir trace'te sadece o request'te gerçekleşen adımlar görünür
(ör. 403'te controller hiç çalışmaz, validation hatasında transaction açılmaz).

## 6. Component Diagram — Learning Trace Engine

Detay: [LEARNING_TRACE_ENGINE.md](LEARNING_TRACE_ENGINE.tr.md).

```mermaid
flowchart LR
  subgraph Instrumentation
    f[TraceFilter] --> rec
    so[SecurityObservationHandler] --> rec
    hi[TraceHandlerInterceptor] --> rec
    asp[LayerTracingAspect] --> rec
    txl[TraceTransactionListener] --> rec
    jdbc[JdbcTraceListener] --> rec
    hib[HibernateEntityEventListener] --> rec
    adv[Request/Response BodyAdvice] --> rec
  end
  rec[TraceRecorder<br/>sanitize + sequence] --> store[TraceStore<br/>bounded, TTL]
  rec --> bus[TraceStreamService<br/>queue → dispatcher thread]
  bus --> sse[SSE emitters per lab session<br/>replay via Last-Event-ID]
```

## 7. Deployment Diagram (local)

```mermaid
flowchart TB
  subgraph Host["Developer machine (Windows / Linux)"]
    fe[Vite dev server :5173]
    be[Spring Boot :8080<br/>mvnw spring-boot:run]
    pg[(PostgreSQL 18 :5432<br/>yerel kurulum / servis)]
  end
  fe --> be --> pg
```

Günlük geliştirme **Docker'sız**: PostgreSQL yerel olarak kurulur (`scripts/setup-db`, ayrıntı:
[LOCAL_SETUP.md](LOCAL_SETUP.tr.md)). `docker-compose.yml` ileriki fazların isteğe bağlı servisleri (Redis, Kafka,
gözlemlenebilirlik yığını) için hazır bekler; hiçbir profil varsayılan olarak başlamaz.

## 8. Spring profilleri

| Profil | Amaç |
|---|---|
| `education` (varsayılan) | Trace engine açık, demo kullanıcı seed'i, Swagger açık, lab reset endpoint'i açık |
| `prod` | Trace stream kapalı, Swagger kapalı, demo seed yok, reset yok |
| `unsafe-lab` | (Phase 5+) Kasıtlı güvensiz endpoint'ler; sadece localhost, açık kullanıcı aksiyonuyla |
| `test` | Entegrasyon testleri: Testcontainers (varsayılan) veya `-Plocal-db` ile yerel `javadeeplab_test` |
