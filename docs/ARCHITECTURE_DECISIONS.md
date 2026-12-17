# Architecture Decision Records

Format: Context → Decision → Alternatives → Consequences. Ürün içindeki "Architecture Decision Lab" (Phase 8)
kullanıcıya etkileşimli ADR'ler sunacak; buradakiler projenin **kendi** kararlarıdır.

---

## ADR-001 — Layered Modular Monolith, package-by-feature

- **Context:** Tek kişilik, local-first, öğretim amaçlı ürün. Pek çok konu (transaction, locking, JPA) tek veritabanı ve tek JVM'de en net gözlemlenir.
- **Decision:** Ana uygulama tek Spring Boot uygulaması; modüller feature bazlı (`ecommerce.product`, `identity`, `trace`, `laboratory`). Katman sınırları ArchUnit ile korunur.
- **Alternatives:** Microservices (gözlem karmaşıklığı ve kaynak maliyeti yüksek), Hexagonal ana uygulama (öğretilecek "klasik Spring katmanları" kaybolur).
- **Consequences:** Distributed systems konuları `laboratories/` altında isteğe bağlı ayrı servislerle anlatılacak. Spring Modulith ileride modül sınırı doğrulaması için değerlendirilecek (BACKLOG).

## ADR-002 — Teknoloji sürümleri (2026-12-16 itibarıyla Maven Central / npm doğrulaması)

| Bileşen | Sürüm | Not |
|---|---|---|
| Spring Boot | **4.2.0** (2026-11-19) | Spring Framework 7.1.0, Spring Security 7.2.0, Hibernate ORM 7.4.15, Jackson 3.1.8, Flyway 12.11, JUnit 6.1.3, Testcontainers 2.0.5 (Boot BOM'undan) |
| springdoc-openapi | 3.3.0 | Boot 4.2.0 üzerine derlenmiş |
| MapStruct | 1.6.3 | 1.7.0 henüz Beta; stable seçildi |
| datasource-proxy | 1.11.2 | Gerçek JDBC gözlemi (SQL, parametre, süre) |
| ArchUnit | 1.5.1 | |
| Java | **Hedef 25 LTS**, 21 uyumlu | Makinede JDK 25 yoksa Maven profili `release 21` ile derler (ADR-003) |
| React / Vite / TS | 19.3 / 8.4 / 5.9 | TypeScript 7 (native) yeni; ekosistem uyumu için 5.9 seçildi (frontend paketinde doğrulandı) |
| Tailwind CSS | 4.3 | `@tailwindcss/vite` |
| @xyflow/react | 13.x | Execution graph |
| PostgreSQL | 18 | Docker image |

Spring Boot 4 notları (eğitim içeriğine de girer): starter'lar modülerleşti (`spring-boot-starter-webmvc`, `spring-boot-starter-flyway`, test slice starter'ları), Jackson 3 paket adı `tools.jackson.*`, JUnit 6.

## ADR-003 — Java 25 hedefi, Java 21 fallback

- **Context:** Brief Java 25 LTS istiyor. Geliştirme makinesinde JDK 21 ve 24 kurulu, 25 değil.
- **Decision:** `pom.xml` `java.version=25`. `jdk-below-25` Maven profili JDK < 25 ile çalışıldığında otomatik aktif olur ve `release 21` ile derler. Ana kaynaklarda Java 22+ API'si kullanılmaz; Java 22–25 özellikleri (ör. scoped values, structured concurrency, primitive patterns) ayrı "Modern Java" lab modülünde, sürüm kontrolüyle gösterilecek. Docker imajı `eclipse-temurin:25`.
- **Consequences:** Kullanıcı JDK 25 kurduğunda hiçbir değişiklik gerekmeden 25 ile derlenir.

## ADR-004 — Trace event'leri için gerçek instrumentation; simülasyon açıkça etiketli

- **Decision:** Her event `observationType` taşır. Instrumentation sadece Spring'in resmi genişleme noktalarıyla yapılır: Servlet Filter, Micrometer Observation (Spring Security), HandlerInterceptor, Spring AOP, `TransactionExecutionListener`, datasource-proxy, Hibernate event listener, `RequestBodyAdvice`/`ResponseBodyAdvice`.
- **Consequences:** Private method, self-invocation ve framework internal çağrılar gözlemlenmiş gibi gösterilmez. Gözlemlenemeyen ama kesin çıkarımlar (ör. "Bean Validation geçti, çünkü controller method'una girildi") `INFERRED` olur.

## ADR-005 — Trace streaming: SSE (WebSocket değil, şimdilik)

- **Context:** Akış tek yönlü (server → client). Reconnect ve `Last-Event-ID` replay tarayıcıda yerleşik.
- **Decision:** `SseEmitter` + lab session bazlı kanal + sınırlı replay buffer. WebSocket, iki yönlü kontrol gerektiren step-execution concurrency labları (Phase 4) için eklenecek.

## ADR-006 — JWT: Spring Security OAuth2 Resource Server + HMAC, anahtar config/env'den

- **Decision:** Login endpoint'i `NimbusJwtEncoder` ile access token üretir; doğrulama resource server'ın `BearerTokenAuthenticationFilter`'ı ile yapılır (custom JWT filter yazılmaz — custom filter yaklaşımı Security Lab'da karşılaştırmalı öğretilecek). Anahtar `LAB_JWT_SECRET` env'den; tanımlı değilse `education` profilinde başlangıçta rastgele üretilir ve loglanmaz.
- **Consequences:** Restart sonrası token'lar geçersiz olur (local için kabul edilebilir). Refresh token rotation Phase 5.

## ADR-007 — Service interface + ServiceImpl

- **Decision:** Kullanıcı standardı ve öğretim hedefi gereği `ProductService` + `ProductServiceImpl`. Interface'in gereksiz olduğu durumlar Phase 3 "Interface-based vs Concrete Service" lab'ında karşılaştırılacak.

## ADR-008 — Lab içerik modeli JSON (classpath), kod değişikliği olmadan genişletilebilir

- **Decision:** `backend/src/main/resources/laboratories/catalog.json` (modül/navigasyon) ve `laboratories/labs/*.json` (lab detayları: teori, senaryolar, parametreler, mülakat soruları, challenge). Backend bunları doğrular ve API'den sunar; frontend generic workspace bileşenleriyle render eder.
- **Consequences:** Yeni lab = yeni JSON + (gerekirse) yeni senaryo endpoint'i. UI yeniden yazılmaz.

## ADR-009 — Kaynak kod paneli: derlenmiş jar'a gömülü, allowlist'li kaynaklar

- **Decision:** Maven build `src/main/java` altını `lab-sources/` olarak classpath'e kopyalar. `GET /api/v1/sources?className=...` sadece `com.javadeeplab.` ile başlayan, regex'le doğrulanmış sınıf adlarını çözer; path traversal mümkün değildir.
