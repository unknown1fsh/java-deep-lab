# Backlog

> **Kaynak artık GitHub.** Backlog'un tek ve güncel kaynağı GitHub issue'ları, milestone'ları ve
> [#32 · Yol haritası ve çalışma sırası](https://github.com/unknown1fsh/java-deep-lab/issues/32) issue'sudur;
> bu dosya oraya taşınan kataloğun tarihsel kaydı olarak durur. Yeni madde için issue aç, bu dosyaya ekleme yapma.

Labels: `area: java|jvm|spring|backend|frontend|database|transaction|locking|security|kafka|redis|visualization|trace-engine|devops|testing|curriculum`,
`type: feature|bug|research|refactor|documentation|epic`, `priority: P0..P3`.

Issue şablonu: Title · Summary · Learning objective · Technical requirements · Implementation scope · Out of scope · Dependencies ·
UI requirements · Visualization requirements · Acceptance criteria · Test scenarios · Estimated effort · Definition of Done.

---

## EPIC-1 Foundation & first vertical slice — `type: epic` `priority: P0` — ✅ (bkz. GitHub milestone'ları)

## EPIC-2 Live Execution Engine — `area: trace-engine` `priority: P0`

| ID | Başlık | Labels | Effort |
|---|---|---|---|
| TE-01 | Compare Executions: iki trace'i yan yana, event hizalama | visualization, P1 | M |
| TE-02 | Trace export/import (JSON) + replay'de import edilmiş trace | trace-engine, P1 | S |
| TE-03 | Trace context propagation: `TaskDecorator` + MDC + SecurityContext | trace-engine, P0 | M |
| TE-04 | Micrometer Observation → OTel bridge, Jaeger linki | devops, P2 | M |
| TE-05 | WebSocket kontrol kanalı (step-execution concurrency labları için, timeout + cleanup) | trace-engine, P1 | L |
| TE-06 | HikariCP connection acquire/release event'leri | database, P1 | S |
| TE-07 | Tomcat/servlet container aşamaları için SIMULATED açıklama düğümleri | visualization, P3 | S |
| TE-08 | Trace store metrikleri (dropped events, active emitters) Actuator'da | devops, P2 | S |
| TE-09 | Playwright E2E: login → create → graph aktif → SQL görünür | testing, P0 | M |

**TE-01 örnek detay**
- *Learning objective:* Aynı işlemin farklı stratejilerle (ör. PUT vs PATCH) ürettiği SQL ve TX farkını görmek.
- *Scope:* İki trace seçimi, layer bazlı hizalama, fark vurgusu (query sayısı, süre, UPDATE kolonları). *Out of scope:* 3+ trace.
- *Acceptance:* `put-product` ve `patch-product` karşılaştırmasında UPDATE kolon farkı ve query count gösterilir.
- *Tests:* Hizalama algoritması unit testi; E2E smoke.
- *DoD:* Bölüm 57 kriterleri.

## EPIC-3 Java & Spring Fundamentals (Phase 3) — `area: java`, `area: spring`

JC-01 Pass-by-value görselleştirme · JC-02 String pool / Integer cache gerçek karşılaştırma · JC-03 BigDecimal finans hesapları ·
JC-04 equals/hashCode bozuk implementasyon + HashSet etkisi · CO-01 HashMap bucket/collision/resize animasyonu (gerçek JDK iç durumundan `reflection` yerine kontrollü model ile, SIMULATED etiketli) ·
CO-02 ArrayList kapasite büyümesi · MJ-01 Stream pipeline görselleştirme · MJ-02 Java 21–25 özellikleri (sürüm kontrollü) ·
JVM-01 İzole JVM (process + `-Xmx64m`) ile OOM / GC lab · CC-01 Thread timeline + race condition (barrier ile deterministik) ·
CC-02 Virtual vs platform thread · SC-01 Bean dependency graph (gerçek `ApplicationContext`ten) · AOP-01 Self-invocation ·
MAP-01 MapStruct üretilmiş kodu gösterme · VAL-01 Custom constraint + cross-field.

## EPIC-4 Database & Transactions (Phase 4) — `area: database`, `area: transaction`, `area: locking`

JPA-01 Entity lifecycle state diagram · JPA-02 N+1 (100 sipariş) + 4 çözüm karşılaştırması · SPEC-01 Dynamic Query Builder (allowlist, predicate tree, count query, EXPLAIN) ·
TX-01 Propagation 7 tür · TX-02 Isolation anomalileri (PostgreSQL MVCC gerçek davranışıyla) · TX-03 Rollback rules · LK-01 Optimistic (10 stok, A=3, B=4) ·
LK-02 Pessimistic + NOWAIT/SKIP LOCKED · LK-03 Comparison mode (8 strateji) · DB-01 Kontrollü deadlock + pg_locks · SQL-01 Execution plan viewer (index öncesi/sonrası).

## EPIC-5 Security (Phase 5) — `area: security`
SEC-01 Refresh token rotation + reuse detection · SEC-02 Role-Permission Matrix ekranı · SEC-03 User/Role yönetimi ekranları ·
SEC-04 Security Scenario Playground (20 senaryo) · SEC-05 Brute-force + rate limiting · SEC-06 `unsafe-lab` OWASP (SQLi, IDOR, mass assignment, path traversal) ·
SEC-07 OAuth2/OIDC (lokal Keycloak profili) · SEC-08 JWKS + asimetrik imza, key rotation.

## EPIC-6 Background & Caching (Phase 6) — SCH-01 Scheduler Control Center · ASY-01 Async + MDC propagation · EVT-01 TransactionalEventListener · BAT-01 CSV import + restart · RED-01 Redis Inspector · RED-02 Cache stampede · RED-03 Distributed lock + fencing token.

## EPIC-7 Distributed (Phase 7) — KAF-01 Kafka Cluster Playground · KAF-02 Rebalance görselleştirme · KAF-03 Retry/DLT · OUT-01 Outbox · SAG-01 Saga state machine · RES-01 Resilience4j senaryoları · WF-01 WebFlux pipeline + blocking detection · SVC-01 Opsiyonel order/inventory/payment servisleri.

## EPIC-8 Engineering Excellence (Phase 8) — DP-01..DP-26 Design patterns · MT-01 Multi-tenancy + RLS · TST-01 Test Execution Center · OBS-01 Live System Health Dashboard · DEV-01 Kubernetes diyagramları · ADR-01 Architecture Decision Lab.

## EPIC-9 Production Academy (Phase 9) — INC-01..INC-45 ([PRODUCTION_INCIDENT_CATALOG.md](PRODUCTION_INCIDENT_CATALOG.md)).

## EPIC-10 Learning Experience (Phase 10) — LP-01 Learning paths · PR-01 Progress + spaced repetition · INT-01 Interview center (300+ soru) · MOCK-01 Mock interview · MEN-01 Mentor (şablon) · AI-01 Opsiyonel Ollama/OpenAI-compatible provider.

## Keşfedilen ek senaryolar (senior)

- **NEW-01** `@DynamicUpdate` olmadan PATCH'in tüm kolonları UPDATE etmesi → write amplification ve trigger/audit etkisi (CRUD lab'a ek Compare senaryosu).
- **NEW-02** `spring.jpa.open-in-view` açık/kapalı farkının trace'te görünmesi (Boot uyarısı neden var?).
- **NEW-03** `ddl-auto=update` ile Flyway çakışması → failed migration incident'ı.
- **NEW-04** PostgreSQL FK index'i eksikken parent delete'in seq scan yapması.
- **NEW-05** Jackson 3 (`tools.jackson`) geçişinde değişen varsayılanlar — migration lab'ı.
