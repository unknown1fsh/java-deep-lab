# Test Strategy

## Piramit

| Katman | Araç | Kapsam (Sprint 1) |
|---|---|---|
| Unit | JUnit 6 (Jupiter), Mockito, AssertJ | `ProductServiceImpl`, `TraceSanitizer`, `TraceStore`, `SortAllowlist` |
| Slice / Web | MockMvc (`spring-boot-starter-webmvc-test`) | ProblemDetail formatı, 401/403 |
| Integration | `@SpringBootTest` + **Testcontainers PostgreSQL 18** + `@ServiceConnection` | CRUD uçtan uca, Flyway, gerçek constraint violation, trace event'lerinin gerçekten üretilmesi |
| Architecture | ArchUnit | Katman kuralları ([ARCHITECTURE.md](../ARCHITECTURE.tr.md) §4) |
| Frontend unit | Vitest | Player reducer (step/seek/filter), graph aktivasyon eşlemesi |
| E2E | Playwright | ⬜ Sprint 2 (TE-09) |
| Contract / Mutation / Property-based / JMH | — | ⬜ Phase 8 |

## Kurallar

- Testler çalıştırılmadan "geçti" denmez; sonuçlar ilgili issue/PR'ye komut çıktısı özetiyle yazılır.
- Integration testleri `@Transactional` rollback'e **güvenmez** (production davranışını maskeler); her test kendi verisini oluşturur ve lab reset API'si / `@Sql` ile temizler.
- Concurrency testleri (Phase 4) `CyclicBarrier`/`CountDownLatch` ile deterministik; `Thread.sleep` ile zamanlama yasak, gerekirse Awaitility.
- Entegrasyon testleri varsayılan olarak Testcontainers ile çalışır (Docker gerekir); Docker yoksa `./mvnw test -Plocal-db`
  aynı testleri yerel `javadeeplab_test` veritabanında çalıştırır (issue #5).

## Komutlar

```powershell
./scripts/run-tests.ps1           # backend + frontend
cd backend; ./mvnw.cmd verify     # backend tümü
cd frontend; npm test             # vitest
```
