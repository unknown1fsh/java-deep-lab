# Production Incident Catalog

Phase 9. Her incident şu yapıyla gelir: description · business impact · initial symptoms · logs · metrics · trace · SQL ·
**önce kullanıcı teşhis eder** (hint 1 → 2 → 3) · RCA · diagnostic steps · temporary mitigation · permanent fix · regression test ·
prevention · postmortem. Hepsi kontrollü fault injection ile, izole ve resetlenebilir. Durum: tümü ⬜.

| # | Incident | Domain / Lab | İzolasyon |
|---|---|---|---|
| 1 | N+1 query | E-commerce orders / JPA | main JVM |
| 2 | LazyInitializationException | JPA | main JVM |
| 3 | DB connection pool exhaustion | Hikari | ayrı küçük pool'lu datasource |
| 4 | Thread pool exhaustion | Async | ayrı executor |
| 5 | Memory leak | JVM | **izole JVM, -Xmx limitli** |
| 6 | OutOfMemoryError | JVM | **izole JVM** |
| 7 | Deadlock | Banking / SQL | lab şeması |
| 8 | Lost update | Inventory | lab şeması |
| 9 | Optimistic locking conflict | Inventory | |
| 10 | Pessimistic lock timeout | Reservation | |
| 11 | Slow SQL query | Orders | |
| 12 | Missing index | Orders (1M satır seed, performance profili) | |
| 13 | Long-running transaction | Banking | timeout |
| 14 | UnexpectedRollbackException | Transactions | |
| 15 | Transactional self-invocation | AOP | |
| 16 | Duplicate payment | Payment | |
| 17 | Duplicate Kafka message | Notification | distributed profil |
| 18 | Kafka consumer lag | Notification | |
| 19 | Kafka rebalance | Notification | |
| 20 | Poison message | Notification | |
| 21 | Redis connection failure | Cache | |
| 22 | Cache stampede | Product cache | |
| 23 | Stale cache | Product cache | |
| 24 | External API timeout | WireMock | |
| 25 | Retry storm | Resilience | |
| 26 | Cascading failure | Optional services | |
| 27 | Circuit breaker open | Resilience | |
| 28 | JWT expiration | Security | |
| 29 | Authorization failure | Security | |
| 30 | Cross-tenant data leakage | Multi-tenancy | |
| 31 | Scheduler overlap | Scheduling | |
| 32 | Duplicate scheduled job | Scheduling (2 instance) | |
| 33 | Batch processing failure | Batch | |
| 34 | Failed DB migration | Flyway | ayrı şema |
| 35 | Invalid environment configuration | Config | ayrı context |
| 36 | Disk space exhaustion | **izole container, tmpfs limitli** | |
| 37 | Timezone calculation bug | Reservation | |
| 38 | Floating-point money bug | Banking | |
| 39 | Incorrect equals/hashCode | Java Core | |
| 40 | ConcurrentModificationException | Collections | |
| 41 | Blocking call on event-loop | WebFlux | |
| 42 | Context propagation failure | Async/Trace | |
| 43 | Outbox publish failure | Distributed | |
| 44 | Saga compensation failure | Distributed | |
| 45 | Graceful shutdown'da yarım işlem | DevOps | ayrı process |
