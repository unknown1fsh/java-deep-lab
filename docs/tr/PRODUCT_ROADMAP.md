# Product Roadmap

Her faz **Definition of Done** ([TEST_STRATEGY.md](TEST_STRATEGY.md) + bölüm 57 kalite kapıları) sağlanmadan kapanmaz.
Gerçek durum: GitHub [milestone'ları](https://github.com/unknown1fsh/java-deep-lab/milestones) ve
[#32 · Yol haritası ve çalışma sırası](https://github.com/unknown1fsh/java-deep-lab/issues/32) issue'su.

| Faz | Başlık | Çıktı (özet) | Acceptance (özet) |
|---|---|---|---|
| 0 | Planning & Architecture | Bu `docs/` klasörü, sürüm doğrulaması, backlog | Dokümanlar implementasyonla tutarlı |
| 1 | Foundation + ilk dikey dilim | Backend/Frontend iskeleti, PostgreSQL+Flyway (yerel kurulum, Compose'suz), ProblemDetail, Validation, Swagger, BaseEntity+audit, UI shell, JWT temel, **Product CRUD Lab uçtan uca** | PRD §3'teki 10 kriter |
| 2 | Live Execution Engine | Player (step/speed/scrubber/compare), trace export/import, compare executions, WebSocket kontrol kanalı, OTel köprüsü | Aynı senaryonun iki çalıştırması yan yana karşılaştırılabilir |
| 3 | Java & Spring Fundamentals | Java Core, Collections (HashMap bucket anim.), Modern Java, JVM (izole JVM), Concurrency (thread timeline), IoC graph, AOP proxy, MVC, DTO/MapStruct, Validation | Her lab ≥1 BREAK + ≥1 FIX senaryosu, testli |
| 4 | Database & Hardcore Transactions | JPA internals, Specification builder, SQL plan viewer, propagation/isolation, optimistic/pessimistic, deadlock | Concurrency deneyleri barrier/latch ile deterministik |
| 5 | Security Engineering | User/role yönetimi, Role-Permission Matrix, refresh rotation, playground, OWASP `unsafe-lab` | 20 security senaryosu gerçek API ile |
| 6 | Background & Caching | Scheduler control center, async/events, Spring Batch, Redis inspector | `standard` profil ile çalışır |
| 7 | Distributed Systems | Kafka playground, outbox/inbox, saga, resilience4j, opsiyonel servisler, WebFlux | `distributed` profil ile çalışır |
| 8 | Engineering Excellence | Patterns, multi-tenancy, test execution center, health dashboard, DevOps, ADR lab | |
| 9 | Production Academy | 45 incident, hint sistemi, RCA, postmortem | Her incident'ta regression test |
| 10 | Learning Experience | Learning paths, progress, spaced repetition, interview center (300+), mentor, opsiyonel AI | AI kapalıyken her şey çalışır |
| 11 | Final Quality & Release | Tam entegrasyon, güvenlik/performans/a11y review, setup doğrulaması | Temiz makinede kurulum |

## Sprint 1 (bu oturum)

1. Phase 0 dokümanları
2. Backend foundation + Learning Trace Engine çekirdeği
3. Identity (JWT) temel
4. Product CRUD Lab (11 senaryo)
5. Frontend shell + Lab Workspace (graph, timeline/player, SQL, data, source, mentor)
6. Yerel PostgreSQL kurulum betikleri (`setup-db` + `doctor`, Windows/Linux)
7. Testler: unit, Testcontainers integration, ArchUnit, frontend unit

## Sprint 2 (öneri)

Phase 2 tamamlanması (compare executions, trace export/import UI, player iyileştirmeleri, Playwright E2E) +
Phase 4'ten **Transaction Propagation Lab** (scenario 25–31) — trace engine'in transaction görselleştirmesini en çok zorlayan konu.
