# PRD — Product Requirements Document

Kaynak: proje brief'i (bölüm 1–60). Bu doküman brief'i **uygulanabilir gereksinimlere** çevirir.
Ayrıntılı laboratuvar listesi: [LABORATORY_CATALOG.md](../LABORATORY_CATALOG.tr.md). Faz planı: [PRODUCT_ROADMAP.md](PRODUCT_ROADMAP.md).

## 1. Vazgeçilmez gereksinimler (NFR-0xx)

| ID | Gereksinim | Doğrulama |
|---|---|---|
| NFR-001 | Gerçek backend + frontend; mock-only ekran yok | Her lab gerçek API çağırır; E2E/integration test |
| NFR-002 | Trace event'leri `OBSERVED / INFERRED / SIMULATED` ile etiketlenir | `TraceEvent.observationType` zorunlu alan, unit test |
| NFR-003 | Trace'lerde password, JWT, secret, Authorization header yok | `TraceSanitizer` + test |
| NFR-004 | Laboratuvar tekrar çalıştırılabilir ve resetlenebilir | `POST /api/v1/laboratories/{id}/reset` |
| NFR-005 | İngilizce varsayılan, Türkçe birinci sınıf | Code review |
| NFR-006 | Sürümler resmî kaynaktan doğrulanır | [ARCHITECTURE_DECISIONS.md](ARCHITECTURE_DECISIONS.md) ADR-002 |
| NFR-007 | Temel mod tek komutla başlar, sadece PostgreSQL gerektirir | `scripts/start-lite.*` |
| NFR-008 | Unsafe deneyler sadece `unsafe-lab` profilinde | Profil koşullu bean + test |
| NFR-009 | Katman kuralları ArchUnit ile doğrulanır | `ArchitectureTest` |
| NFR-010 | Trace buffer'ları sınırlı, retention'lı | `lab.trace.*` config, cleanup job |

## 2. Fonksiyonel gereksinim grupları

| Grup | Kapsam (özet) | Faz |
|---|---|---|
| FR-TRACE | Trace event modeli, instrumentation, SSE streaming, replay, export | 2 (çekirdeği Phase 1 dikey dilimde) |
| FR-PLAYER | Live/Replay, pause/resume, step, speed, scrubber, filtreler, compare | 2 |
| FR-CRUD | Product CRUD + PUT/PATCH + pagination + validation + conflict | 1 (dikey dilim) |
| FR-SEC | JWT login, RBAC + permission, 401/403 senaryoları, user/role yönetimi | 1 (temel) / 5 |
| FR-JAVA | Java core, collections, modern Java, JVM, concurrency labları | 3 |
| FR-DATA | JPA internals, specification builder, SQL plan viewer | 4 |
| FR-TX | Propagation, isolation, rollback rules, locking, deadlock | 4 |
| FR-BG | Scheduling, async, events, batch, Redis | 6 |
| FR-DIST | Kafka, outbox, saga, resilience, WebFlux | 7 |
| FR-ENG | Design patterns, multi-tenancy, testing center, observability, DevOps | 8 |
| FR-INC | 45 production incident senaryosu | 9 |
| FR-LEARN | Learning paths, progress, interview center (300+ soru), mentor | 10 |

## 3. Dikey dilim (Sprint 1) kabul kriterleri

1. `scripts/start-lite` PostgreSQL'i başlatır; backend Flyway migration'larını uygular.
2. Demo kullanıcıyla JWT login yapılır.
3. Frontend "Product CRUD Lab" ekranında senaryo seçilir ve çalıştırılır.
4. İşlem öncesi SSE bağlantısı `ready` durumundadır.
5. Gerçekleşen aşamalar canlı görünür: HTTP → Security → DispatcherServlet/Handler → Controller → Mapper → Service proxy → Transaction begin → Repository → SQL (JDBC) → Hibernate entity event → Commit/Rollback → Response serialization → HTTP response.
6. Yanlış senaryolar (validation hatası, duplicate SKU, stale version, yetkisiz silme) gerçek hata ve gerçek rollback/401/403 üretir.
7. SQL console gerçek SQL, parametre, süre ve query sayısını gösterir.
8. Data inspector Hibernate'in gördüğü before/after state'i ve değişen alanları gösterir.
9. Event seçildiğinde kaynak kod paneli ilgili gerçek sınıfı açar.
10. Backend unit + integration (Testcontainers) + ArchUnit testleri ve frontend unit testleri geçer.

## 4. Kapsam dışı (Sprint 1)

Redis, Kafka, observability stack entegrasyonu, AI mentor, arbitrary code execution, OAuth2/OIDC, interview center içeriği.
Bunlar [BACKLOG.md](BACKLOG.md) içindedir.
