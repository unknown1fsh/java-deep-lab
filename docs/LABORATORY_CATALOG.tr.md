[English](LABORATORY_CATALOG.md) · Türkçe

# Laboratory Catalog

Durum anahtarı: ✅ çalışır ve test edildi · 🟡 kısmi · ⬜ planlandı.
Makine tarafından okunan kaynak: `backend/src/main/resources/laboratories/catalog.json` (navigasyon + durum) ve `labs/*.json` (detay).

## Modüller (navigasyon)

| Modül | Faz | Durum |
|---|---|---|
| CRUD (Product CRUD Lab) | 1 | ✅ |
| Spring MVC (request lifecycle — CRUD lab içinde) | 1–3 | 🟡 |
| Security (JWT login, RBAC, 401/403 — CRUD lab içinde) | 1 / 5 | 🟡 |
| Swagger | 1 | 🟡 (yapılandırma hazır, ayrı lab ekranı yok) |
| Java Core, Collections, Modern Java, JVM & Memory, Concurrency | 3 | ⬜ |
| Spring Core (Bean Dependency Graph Lab, Self-Invocation Trap Lab, MapStruct Generated Code Lab, Custom Validation Lab, Jackson 3 Defaults Lab) | 5 | 🟡 |
| Spring AOP, DTO & Mapping | 3 | ⬜ |
| JPA & Hibernate (Entity Yaşam Döngüsü Lab'ı), Specifications, Transactions (Transaction Yayılımı Lab'ı, Transaction İzolasyonu Lab'ı, Transaction Rollback Kuralları Lab'ı), Locking (Optimistic Locking Lab'ı, Pessimistic Locking Labı, Locking Strategies Labı), SQL | 4 | 🟡 |
| Scheduling, Async, Spring Batch, Redis | 6 | ⬜ |
| Kafka, Distributed Systems, WebFlux | 7 | ⬜ |
| Design Patterns, Multi-Tenancy, Testing, Observability, DevOps, Architecture Decisions | 8 | ⬜ |
| Production Incidents | 9 | ⬜ |
| Learning Paths, Interview Center, Code Playground, Personal Progress | 10 | ⬜ |

## Lab metadata şeması

`id, title, category, difficulty, description, prerequisites, learningObjectives, theoryContent, scenarios[], parameters[],
expectedBehavior, expectedErrors, visualizations, sourceReferences, interviewQuestions[], challenges[], estimatedDuration, completionCriteria`

Senaryo: `id, title, kind (HAPPY|BREAK|FIX|COMPARE), teachingStep (LEARN…REMEMBER), request template, actor (demo user),
expected (HTTP status, events that must appear), explanation`.

## 100 zorunlu uçtan uca senaryo

| # | Senaryo | Modül | Faz | Durum |
|---|---|---|---|---|
| 1 | Kullanıcı kaydı ve password hashing | Security | 5 | ⬜ |
| 2 | Başarılı login ve JWT oluşturulması | Security | 1 | ✅ (CRUD lab "login" adımı) |
| 3 | Refresh token rotation | Security | 5 | ✅ (`refresh-token` labı) |
| 4 | Role-based authorization | Security | 1 | 🟡 (rol → permission, gerçek 403) |
| 5 | Permission-based authorization | Security | 1 | ✅ (`delete-as-manager` 403) |
| 6 | Resource ownership kontrolü | Security | 5 | ⬜ |
| 7 | Product CRUD | CRUD | 1 | ✅ |
| 8 | Partial product update | CRUD | 1 | ✅ (PATCH, dirty fields) |
| 9 | MapStruct entity-DTO dönüşümü | DTO & Mapping | 1/3 | 🟡 (trace'te mapper katmanı; üretilen kod görüntüleme Phase 3) |
| 10 | Custom Bean Validation | Validation | 3 | ✅ (`custom-validation` lab'ı) |
| 11 | Dynamic Specification filtering | Specifications | 4 | ✅ (`specifications` lab'ı) |
| 12 | Multi-column sorting | CRUD | 1 | ✅ (allowlist'li sort) |
| 13 | Pagination ve count query | CRUD | 1 | ✅ (SQL console'da count query) |
| 14 | Offset vs keyset pagination | CRUD | 4 | ⬜ |
| 15 | Parent-child entity kaydetme | JPA | 4 | ⬜ |
| 16 | Cascade delete | JPA | 4 | ⬜ |
| 17 | Orphan removal | JPA | 4 | ⬜ |
| 18 | Entity lifecycle | JPA | 4 | ✅ (`entity-lifecycle` lab'ı) |
| 19 | Dirty checking | JPA | 1/4 | ✅ (`dirty-checking` lab'ı; PATCH'te de `save()` çağrılmadan UPDATE gözlenir) |
| 20 | Flush vs commit | JPA | 4 | ⬜ |
| 21 | First-level cache | JPA | 4 | ⬜ |
| 22 | N+1 query | JPA | 5 | ✅ (`n-plus-one` lab'ı) |
| 23 | Fetch join optimizasyonu | JPA | 4 | ⬜ |
| 24 | DTO projection | JPA | 4 | ⬜ |
| 25 | Banka transferi commit | Transactions | 4 | ⬜ |
| 26 | Banka transferi rollback | Transactions | 4 | ⬜ |
| 27 | Checked exception rollback | Transactions | 4 | ✅ (`transaction-rollback` lab'ı) |
| 28 | REQUIRED propagation | Transactions | 4 | ✅ (`transaction-propagation` lab'ı) |
| 29 | REQUIRES_NEW propagation | Transactions | 4 | ✅ (`transaction-propagation` lab'ı) |
| 30 | NESTED transaction | Transactions | 4 | ✅ (`transaction-propagation` lab'ı) |
| 31 | Transaction self-invocation | Transactions/AOP | 4 | ⬜ |
| 32 | Non-repeatable read | Transactions | 4 | ✅ (`transaction-isolation` lab'ı) |
| 33 | Lost update | Locking | 4 | ✅ (`transaction-isolation` lab'ı) |
| 34 | Write skew | Transactions | 4 | ✅ (`transaction-isolation` lab'ı) |
| 35 | Serializable transaction retry | Transactions | 4 | ⬜ |
| 36 | Optimistic locking | Locking | 4 | ✅ (`optimistic-locking` lab'ı) |
| 37 | Pessimistic locking | Locking | 4 | ⬜ |
| 38 | Lock timeout | Locking | 4 | ⬜ |
| 39 | Database deadlock | SQL/Locking | 4 | ⬜ |
| 40 | Atomic inventory update | Locking | 4 | ⬜ |
| 41 | Idempotent payment | Distributed | 7 | ⬜ |
| 42 | Duplicate request prevention | Distributed | 7 | ⬜ |
| 43 | Concurrent reservation | Locking | 4 | ⬜ |
| 44 | JVM race condition | Concurrency | 3 | ⬜ |
| 45 | Java deadlock | Concurrency | 3 | ⬜ |
| 46 | Thread pool saturation | Concurrency | 3 | ⬜ |
| 47 | Virtual thread comparison | Concurrency | 3 | ⬜ |
| 48 | Async notification | Async | 6 | ⬜ |
| 49 | Spring domain event | Async | 6 | ⬜ |
| 50 | Transactional event listener | Async | 6 | ⬜ |
| 51 | Scheduled report | Scheduling | 6 | ⬜ |
| 52 | Scheduler overlap | Scheduling | 6 | ✅ |
| 53 | Distributed scheduler locking | Scheduling | 6 | ✅ |
| 54 | Spring Batch CSV import | Batch | 6 | ⬜ |
| 55 | Batch failure ve restart | Batch | 6 | ⬜ |
| 56 | Redis cache hit | Redis | 6 | ⬜ |
| 57 | Redis cache miss | Redis | 6 | ⬜ |
| 58 | Cache invalidation | Redis | 6 | ⬜ |
| 59 | Cache stampede | Redis | 6 | ⬜ |
| 60 | Distributed locking | Redis | 6 | ⬜ |
| 61 | Kafka producer-consumer | Kafka | 7 | ⬜ |
| 62 | Kafka partition distribution | Kafka | 7 | ⬜ |
| 63 | Consumer group rebalancing | Kafka | 7 | ⬜ |
| 64 | Consumer lag | Kafka | 7 | ⬜ |
| 65 | Duplicate message processing | Kafka | 7 | ⬜ |
| 66 | Retry topic | Kafka | 7 | ⬜ |
| 67 | Dead Letter Topic | Kafka | 7 | ⬜ |
| 68 | Transactional Outbox | Distributed | 7 | ⬜ |
| 69 | Idempotent consumer | Distributed | 7 | ⬜ |
| 70 | Saga success flow | Distributed | 7 | ⬜ |
| 71 | Saga compensation flow | Distributed | 7 | ⬜ |
| 72 | External API timeout | Distributed | 7 | ⬜ |
| 73 | Circuit breaker | Distributed | 7 | ⬜ |
| 74 | Retry + exponential backoff | Distributed | 7 | ⬜ |
| 75 | Rate limiting | Security/Distributed | 5/7 | ⬜ |
| 76 | Multi-tenant isolation | Multi-Tenancy | 8 | ⬜ |
| 77 | Audit history | Auditing | 8 | ⬜ (audit kolonları ✅) |
| 78 | Database index optimization | SQL | 4 | ⬜ |
| 79 | Connection pool exhaustion | Incidents | 9 | ⬜ |
| 80 | Reactive backpressure | WebFlux | 7 | ⬜ |
| 81 | Blocking call in WebFlux | WebFlux | 7 | ⬜ |
| 82 | Memory leak investigation | JVM | 3/9 | ⬜ |
| 83 | JVM GC visualization | JVM | 3 | ⬜ |
| 84 | Unit test execution | Testing | 8 | ⬜ |
| 85 | Integration test execution | Testing | 8 | ⬜ |
| 86 | Security integration test | Testing | 8 | ⬜ |
| 87 | Testcontainers database test | Testing | 8 | ⬜ (projede test olarak ✅, lab ekranı yok) |
| 88 | ArchUnit architecture validation | Testing | 8 | ⬜ (projede test olarak ✅, lab ekranı yok) |
| 89 | API contract test | Testing | 8 | ⬜ |
| 90 | Distributed tracing | Observability | 8 | ⬜ |
| 91 | Graceful shutdown | DevOps | 8 | ⬜ |
| 92 | Failed migration recovery | DevOps | 8 | ⬜ |
| 93 | Structured logging | Observability | 8 | ⬜ |
| 94 | SQL injection prevention | Security (unsafe-lab) | 5 | ⬜ |
| 95 | IDOR prevention | Security (unsafe-lab) | 5 | ⬜ |
| 96 | Secure file upload | Security | 5 | ⬜ |
| 97 | BigDecimal financial calculation | Java Core | 3 | ⬜ |
| 98 | Timezone-safe scheduling | Scheduling | 6 | ✅ |
| 99 | Strategy Pattern payment routing | Design Patterns | 8 | ⬜ |
| 100 | End-to-end order lifecycle | Distributed | 7 | ⬜ |

## Sprint 1'de çalışan Product CRUD Lab senaryoları

| Senaryo id | Tür | Aktör | Beklenen |
|---|---|---|---|
| `list-products` | HAPPY | customer | 200, `SELECT ... LIMIT` + `SELECT count(*)`, read-only TX |
| `get-product` | HAPPY | customer | 200 + ETag, read-only TX |
| `create-product` | HAPPY | manager | 201, INSERT, TX commit, Hibernate PostInsert |
| `create-product-invalid` | BREAK | manager | 400 ProblemDetail, controller/TX yok |
| `create-product-duplicate-sku` | BREAK | manager | 409, INSERT denendi → constraint violation → TX rollback |
| `put-product` | HAPPY | manager | 200, tüm kolonları içeren UPDATE |
| `patch-product` | HAPPY / Learn | manager | 200, `save()` çağrılmadan dirty checking ile UPDATE, değişen alanlar |
| `patch-product-dynamic` | COMPARE | manager | 200, aynı PATCH `@DynamicUpdate` eşlemesiyle; Compare görünümünde UPDATE kolon farkı (write amplification) |
| `put-product-stale-version` | BREAK | manager | 409 `PRODUCT_VERSION_CONFLICT`, UPDATE yok, rollback |
| `delete-product-forbidden` | BREAK | manager | 403, controller'a hiç ulaşılmaz |
| `delete-product` | HAPPY | admin | 204, DELETE, commit |
| `unauthenticated-request` | BREAK | (token yok) | 401, sadece servlet + security katmanları |

## Pass-by-Value Lab (Java Core, JC-01)

Her istek iki `Box` nesnesi üzerinde gerçek bir Java metodu çalıştırır; çağrıdan önce, metodun içinde ve sonra stack frame'lerini ve heap nesnelerini kaydeder. Referans, nesnenin gerçek `System.identityHashCode` değeridir: bellek görünümü simülasyon değil, gözlemdir. Giriş gerektirmez.

| Senaryo id | Tür | Bellek görünümünde görülen |
|---|---|---|
| `swap-does-not-swap` | BREAK | `swap()` içinde `x` ve `y` yer değiştirir; çağıranın `a` ve `b` referansları aynı kalır |
| `mutate-vs-reassign` | HAPPY | `rename()` paylaşılan nesneyi değiştirir, çağıran bunu görür; `replace()` yalnızca kopyayı başka nesneye yönlendirir |
| `return-the-new-values` | FIX | metot referansları yeni sırayla döndürür, çağıran onları atar |

## String Pool & Integer Cache Lab (Java Core, JC-02)

İki değeri sunucu JVM'inde `==` ve `equals` ile karşılaştırır. İki sonuç da kod çalışırken hesaplanır, önceden yazılmaz; bellek görünümü iki değişkenin tek bir nesneyi mi yoksa iki nesneyi mi gösterdiğini çizer.

| Senaryo id | Tür | JVM'in cevabı |
|---|---|---|
| `strings-compared-with-double-equals` | BREAK | iki literal havuzdaki tek nesneyi paylaşır; `new String("java")` ikinci bir nesnedir, `==` false |
| `intern-returns-the-pooled-string` | FIX | `intern()` havuzdaki nesneyi döndürür, `==` true olur |
| `compile-time-vs-runtime-concat` | COMPARE | `"ja" + "va"` literale katlanır; `prefix + "va"` yeni bir String üretir |
| `integer-cache-boundary` | BREAK | `127` iki kez Integer önbelleğinden gelir; varsayılan önbellekte `128` iki nesne verir |

## BigDecimal Money Lab (Java Core, JC-03)

Parayı sunucu JVM'inde `double` ve `BigDecimal` ile hesaplar. Her değer kod çalışırken hesaplanır; yalnızca beklenen tutarlar, yani bir insanın kâğıda yazdığı değerler sabittir. Hesap sekmesi her ifadeyi sonucu, tipi ve beklenen tutarla listeler; farklı olan değerleri işaretler.

| Senaryo id | Tür | JVM'in cevabı |
|---|---|---|
| `double-loses-cents` | BREAK | `0.1 + 0.2`, `0.30000000000000004`; on kez `0.10`, `0.9999999999999999` |
| `bigdecimal-from-a-string` | FIX | `new BigDecimal(0.1)` ikili hatayı korur; `new BigDecimal("0.1")` ve `valueOf` tam olarak `0.1` tutar |
| `equals-sees-the-scale` | COMPARE | `2.0` ve `2.00`: `equals` false, `compareTo` 0, `HashSet` ikisini de tutar |
| `divide-needs-a-rounding-mode` | FIX | `10 / 3` `ArithmeticException` fırlatır; ölçek 2 ve `HALF_EVEN` ile `3.33` |
| `half-up-vs-half-even` | COMPARE | `0.125 … 0.155` tutarları `HALF_UP` ile yuvarlanınca toplam `0.58`, `HALF_EVEN` ile `0.56` |

## equals & hashCode Lab (Java Core, JC-04)

`equals` ve `hashCode`'u sunucu JVM'inde tanımlar ve gerçek bir `HashSet` içinde çalıştırır. Her değer kod çalışırken hesaplanır; yalnızca beklenen cevaplar sabittir. Hesap sekmesi her ifadeyi sonucu, tipi ve beklenen cevapla listeler; farklı olan değerleri işaretler.

| Senaryo id | Tür | JVM'in cevabı |
|---|---|---|
| `no-override-two-copies` | BREAK | ezme yok: `equals` false, `HashSet` `Point(1, 2)`'nin iki kopyasını tutar |
| `equals-without-hash-code` | BREAK | `equals` true ama hash kodları farklı; küme ikisini de tutar, `contains` false |
| `override-both` | FIX | ikisini de ezmek ya da bir record, eşit hash kodları, tek eleman ve `contains` için true verir |
| `mutating-a-key` | BREAK | `p.x = 5` sonrası `contains` ve `remove`, kümede hâlâ duran nesneyi bulamaz |
| `constant-hash-code` | COMPARE | sabit `42` doğrudur ama 1000 anahtarın hepsini tek bucket'a koyar |

Tanım: [equals-hashcode.json](../backend/src/main/resources/laboratories/labs/equals-hashcode.json), Türkçe katman: [equals-hashcode.tr.json](../backend/src/main/resources/laboratories/labs/i18n/equals-hashcode.tr.json).

## HashMap Internals Lab (Collections, CO-01)

`java.util.HashMap`'in put yolunu küçük bir `BucketTable` ile modeller: hash yayma ve bucket maskesi, çakışma zincirleri ve her zinciri bölen yük faktörü büyümesi. Her put `SİMÜLE` olarak izlenir; son bir `GÖZLEMLENEN` not aynı anahtarları sunucu JVM'inde gerçek bir `java.util.HashMap`'e koyar ve cevaplarını Hesap sekmesinde listeler.

| Senaryo id | Tür | Modelin ve gerçek HashMap'in gösterdiği |
|---|---|---|
| `where-a-key-lands` | COMPARE | `apple` ve `cherry` 1. bucket'a, `banana` ve `date` 0. bucket'a, `elderberry` 12. bucket'a düşer |
| `collisions-build-a-chain` | BREAK | `Aa` ve `BB` `2112` hashCode'unu, dört karakterli dört anahtar `2031744`'ü paylaşır; 2 ve 4 elemanlı zincirler oluşur |
| `resize-doubles-the-table` | BREAK | 13. Integer anahtar 12 eşiğini aşar: kapasite 16 → 32, eşik 24, `16, 24, 48, 56, 80, 88` anahtarları index + 16'ya taşınır |
| `presize-the-map` | FIX | `HashMap.newHashMap(13)` 32 kapasite ve 24 eşikle başlar; 13 anahtar büyüme olmadan sığar |

Tanım: [hashmap-internals.json](../backend/src/main/resources/laboratories/labs/hashmap-internals.json), Türkçe katman: [hashmap-internals.tr.json](../backend/src/main/resources/laboratories/labs/i18n/hashmap-internals.tr.json).

## ArrayList Capacity Lab (Collections, CO-02)

`java.util.ArrayList`'in kapasite büyümesini küçük bir `CapacityModel` ile modeller: varsayılan olarak ilk add'de 10 ayırma, `oldCapacity + max(minCapacity - oldCapacity, oldCapacity >> 1)` ile 1.5× büyüme, açık sıfırlı `new ArrayList<>(0)` durumu, `ensureCapacity` ve `trimToSize`. Her deney, her ayırmayla ve öğretilen toplamlarla `SİMÜLE` olarak izlenir; son bir `GÖZLEMLENEN` not aynı betiği sunucu JVM'inde gerçek bir `java.util.ArrayList` üzerinde oynatır ve cevaplarını Hesap sekmesinde listeler. `elementData` özel olduğu ve yansıma ile okunmadığı için model simüle edilmiştir.

| Senaryo id | Tür | Modelin ve gerçek ArrayList'in gösterdiği |
| --- | --- | --- |
| `default-growth` | BREAK | 100 add, 1, 11, 16, 23, 34, 50, 74. add'lerde 0 → 10 → 15 → 22 → 33 → 49 → 73 → 109 büyür ve 202 eleman kopyalar |
| `zero-capacity` | COMPARE | `new ArrayList<>(0)` 1, 2, 3, 4, 6, 9, 13 büyür ve 25 eleman kopyalar; varsayılan ilk add'de 10 ayırmanın aksine |
| `give-it-a-capacity` | FIX | `new ArrayList<>(100)` ve `ensureCapacity(100)` 100 add için birer kez ayırır ve 0 eleman kopyalar |
| `trim-to-size` | COMPARE | 90 remove, boyutu kapasite 109'da 10 bırakır; `trimToSize()` 10'a küçültür ve 10 eleman kopyalar |

Tanım: [arraylist-capacity.json](../backend/src/main/resources/laboratories/labs/arraylist-capacity.json), Türkçe katman: [arraylist-capacity.tr.json](../backend/src/main/resources/laboratories/labs/i18n/arraylist-capacity.tr.json).

## Stream Pipeline Lab (Modern Java, MJ-01)

MJ-01 sunucu JVM'inde gerçek Java Stream hatları çalıştırır ve her aşama lambda'sının aldığı her çağrıyı kaydeder; bu yüzden iz `GÖZLEMLENEN`'dir: aşamalar, kaynak elemanlar, aşama ve eleman indeksi ile sonucu olan çağrılar, sonuç, toplam çağrı ve dokunulmamış elemanlar `data.pipeline` içinde yer alır. `find-first-vs-count` iki hattı iki notta izler; son bir `GÖZLEMLENEN` not öğretilen olguları Hesap sekmesinde kontrol eder.

| Senaryo id | Tür | Gözlemlenen hattın gösterdiği |
| --- | --- | --- |
| `lazy-no-terminal` | BREAK | terminal işlem olmadan `filter` ve `map`: 0 çağrı ve 8 elemanın tümüne dokunulmaz |
| `vertical-order` | HAPPY | `filter(even).map(*10).toList()`: filter(1), filter(2), map(2), filter(3), ... 12 çağrı, sonuç `[20, 40, 60, 80]` |
| `short-circuit-limit` | COMPARE | `limit(2)` 4 eşlendikten sonra durur; 5..8'e hiç dokunulmaz (4 dokunulmamış eleman) |
| `sorted-barrier` | BREAK | `peek -> sorted() -> map(*10) -> toList()`: 5 peek ve buffered çağrısının tümü ilk map'ten önce biter |
| `find-first-vs-count` | COMPARE | `filter(n > 3).findFirst()` 4 filter çağrısı yapar ve 4'ü yayınlar; `count()` 8 filter çağrısı yapar ve 5 döndürür |

Tanım: [stream-pipeline.json](../backend/src/main/resources/laboratories/labs/stream-pipeline.json), Türkçe katman: [stream-pipeline.tr.json](../backend/src/main/resources/laboratories/labs/i18n/stream-pipeline.tr.json).

## Java 21–25 Özellikleri Lab (Modern Java, MJ-02)

MJ-02, Java 21–25 özelliklerini gerçekten çalışan JVM'e göre gösterir. Lab yalnızca Java 21 sözdizimi ve API'leriyle Java 21 için derlenir; bu yüzden desen eşleme ve sequenced koleksiyonlar doğrudan çalışırken Java 24 `Gatherers` ve Java 25 `ScopedValue`, `Runtime.version().feature()` ve yansıma ile tespit edilir: varsa gerçekten çalıştırılır, yoksa gereken sürümle birlikte `unavailable on Java N` olarak raporlanır. Her deney, olgularını Hesap sekmesinde `GÖZLEMLENEN` bir notla izler.

| Senaryo id | Tür | Çalışan JVM'in cevabı |
| --- | --- | --- |
| `runtime-version` | COMPARE | `Runtime.version().feature()`, `java.vendor` ve `SequencedCollection` (21), `Gatherers` (24), `ScopedValue` (25) var mı? |
| `pattern-matching` | HAPPY | sealed `Shape` ve kayıtlar `switch` kayıt parçalama desenleri ve bir `when` korumasıyla sınıflandırılır |
| `sequenced-collections` | COMPARE | `getFirst`, `getLast`, `reversed`, `addFirst`, `firstEntry` ve `pollLastEntry`; `get(0)`, `get(size - 1)` ve iterator ile karşılaştırma |
| `stream-gatherers` | HAPPY | Java 24+: 1..7 üzerinde `windowFixed(3)` `[[1, 2, 3], [4, 5, 6], [7]]` verir; öncesi: kullanılamaz, Java 24 gerekir |
| `scoped-values` | HAPPY | Java 25+: `where(key, "alice").run(...)` içeride `alice` okur, dışarıda `isBound` false olur; öncesi: kullanılamaz, Java 25 gerekir |

Tanım: [java-features.json](../backend/src/main/resources/laboratories/labs/java-features.json), Türkçe katman: [java-features.tr.json](../backend/src/main/resources/laboratories/labs/i18n/java-features.tr.json).

## İzole JVM OOM ve GC Lab (JVM & Memory)

JVM-01, tek bir sınıf dosyasının kopyasını tutan geçici bir dizinden ayrı bir alt JVM'i `-Xmx64m -Xms16m -XX:+UseSerialGC ... -Xlog:gc:stdout` ile başlatır; böylece sızdıran kod sunucu JVM'inde hiç çalışmaz. Üretimdeki `-Xmx256m` ve `-XX:+ExitOnOutOfMemoryError` ayarları geçerli olmasın diye `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS` ve `_JAVA_OPTIONS` alt sürecin ortamından çıkarılır; tek semaphore aynı anda bir alt sürece izin verir ve ikinci istek `409 JVM_LAB_BUSY` alır. Her deney iki `GÖZLEMLENEN` not izler: birebir komut satırı (ortam değişkenleri olmadan) ve Hesap sekmesindeki ayrıştırılmış olgular.

| Senaryo id | Tür | Alt JVM'in gerçekte yaptığı |
| --- | --- | --- |
| `heap-oom` | BREAK | tutulan 1 MB diziler 64 MB heap'i yaklaşık 61 MB'a kadar doldurur, sonra `OutOfMemoryError: Java heap space` ve çıkış kodu 3 |
| `no-leak` | FIX | aynı 256 MB dört dizilik kayan pencereden geçer; çıkış kodu 0 ve en az bir GC duraklaması |
| `gc-log` | HAPPY | `Pause Young (Allocation Failure) 4M->0M(15M) 0.145ms` gibi birleşik GC günlük satırları Young, Full ve toplam duraklama ms olarak ayrıştırılır |

Tanım: [jvm-memory.json](../backend/src/main/resources/laboratories/labs/jvm-memory.json), Türkçe katman: [jvm-memory.tr.json](../backend/src/main/resources/laboratories/labs/i18n/jvm-memory.tr.json).


## İş Parçacığı Zaman Çizelgesi ve Yarış Durumu Lab'ı (Concurrency)

CC-01 sunucu JVM'inde paylaşılan bir sayaç üzerinde gerçek platform iş parçacıkları çalıştırır ve her iş parçacığının attığı her adımı `data.threads` içinde kaydeder: şeritler, global `seq` değerli adımlar, beklenen ve gerçek sayaç ile kayıp güncellemeler. `lost-update` bariyeri iki okumanın da herhangi bir yazmadan önce bitmesini zorlar, böylece kötü araya girme deterministik olarak gerçekleşir: iki iş parçacığı da 0 okur ve 1 yazar, 2 beklenirken sayaç 1'de kalır. `synchronized-fix` ve `atomic-fix` aynı iki artırmayı bir monitor ya da CAS döngüsüyle sayar; `unsynchronized-loop` 4 x 10 000 düz artırma çalıştırır ve çalıştırmaya göre değişen gerçek toplamı (en fazla 40 000) raporlar. Her deney iki `GÖZLEMLENEN` not izler: Thread görünümündeki iş parçacığı zaman çizelgesi ve Hesap sekmesindeki olgular.

| Senaryo id | Tür | İş parçacığı zaman çizelgesinin gösterdiği |
| --- | --- | --- |
| `lost-update` | BREAK | iki iş parçacığı da bariyerde 0 READ ve WAIT yapar, sonra ikisi de 1 WRITE eder: beklenen 2, gerçek 1, kayıp güncelleme 1 |
| `synchronized-fix` | FIX | `synchronized (lock)` içinde LOCK, READ, WRITE, UNLOCK: beklenen 2, gerçek 2, kayıp güncelleme 0 |
| `atomic-fix` | FIX | `AtomicInteger.incrementAndGet()` CAS 1 ve CAS 2 kaydeder: beklenen 2, gerçek 2, kayıp güncelleme 0 |
| `unsynchronized-loop` | COMPARE | dört şerit 10 000 düz `counter++` etrafında START ve END: beklenen 40 000, gerçek çalıştırmaya göre değişir ve en fazla 40 000 |

Tanım: [race-condition.json](../backend/src/main/resources/laboratories/labs/race-condition.json), Türkçe katman: [race-condition.tr.json](../backend/src/main/resources/laboratories/labs/i18n/race-condition.tr.json).

## Sanal ve Platform İş Parçacıkları Lab'ı (Concurrency)

CC-02 aynı işi sunucu JVM'inde sanal iş parçacıklarında ve sınırlı bir platform iş parçacığı havuzunda çalıştırır ve iki duvar saati süresini de `System.nanoTime()` ile ölçer. `blocking-tasks`, her biri 50 ms uyuyan 2 000 görevi `Executors.newVirtualThreadPerTaskExecutor()` ve `Executors.newFixedThreadPool(100)` ile gönderir: sanal çalıştırma yaklaşık tek bir uykuda biterken platform havuzu en az `ceil(2000 / 100) * 50 = 1000 ms` sürer; lab iki süreyi, hızlanma katsayısını ve teorik en az süreyi raporlar. `carrier-threads`, 5 ms uyuyup sonra `Thread.currentThread().toString()` ve `isVirtual()` bildiren 200 sanal iş parçacığı çalıştırır ve `@` işaretinden sonraki farklı taşıyıcı adlarını `Runtime.getRuntime().availableProcessors()` değerinin yanında sayar. `cpu-bound`, `2 * availableProcessors` sabit CPU döngüsünü ikisinde de çalıştırır ve süreleri beklenti olmadan raporlar: sanal iş parçacıkları CPU işini hızlandırmaz. `synchronized-pinning`, `synchronized` içinde 20 ms uyuyan `availableProcessors * 4` sanal iş parçacığı çalıştırır; Java feature sürümünü, duvar saati süresini ve JEP 491'in var olup olmadığını (Java 24+) raporlar. Her deney Hesap sekmesindeki olgularla bir `GÖZLEMLENEN` not izler; tek bir semaphore aynı anda bir deneye izin verir ve ikinci istek `409 VIRTUAL_THREADS_LAB_BUSY` alır.

| Senaryo id | Tür | Çalışan JVM'in ölçtüğü |
| --- | --- | --- |
| `blocking-tasks` | COMPARE | 2 000 × 50 ms uyku: sanal iş parçacıkları yaklaşık 50 ms, 100 platform iş parçacığından oluşan sabit havuz en az 1000 ms, hızlanma katsayısı ve "sanal platform süresinin yarısından hızlı" kesin kontrolü |
| `carrier-threads` | HAPPY | 200 sanal iş parçacığı, tümünde `isVirtual()` true, `1 <= taşıyıcı <= availableProcessors` farklı taşıyıcı platform iş parçacığı |
| `cpu-bound` | BREAK | `2 * işlemci` CPU döngüsü sanal iş parçacıklarında ve `işlemci` kadar platform havuzunda: yaklaşık aynı süre, oran bilgilendirme amaçlı |
| `synchronized-pinning` | COMPARE | `synchronized` içinde uyuyan `4 * işlemci` sanal iş parçacığı: duvar saati süresi ve `Runtime.version().feature()` değerinden JEP 491 olgusu (Java 24+) |

Tanım: [virtual-threads.json](../backend/src/main/resources/laboratories/labs/virtual-threads.json), Türkçe katman: [virtual-threads.tr.json](../backend/src/main/resources/laboratories/labs/i18n/virtual-threads.tr.json).

## Bean Bağımlılık Grafiği Lab'ı (Spring Core)

SC-01 çalışan gerçek uygulama bağlamını bir bean bağımlılık grafiği olarak okur ve iki yalıtılmış alt bağlam çalıştırır. `application-graph` çalışan `ConfigurableListableBeanFactory`'yi gezer, `com.javadeeplab` altında olan ve identity, security ya da yapılandırma özelliği tutucu olmayan beanleri tutar, düğümleri modüle ve bean adına göre sıralar, grafiği 120 düğümle sınırlar ve `RaceController` ile `RaceService` dahil gerçek bağımlılık kenarlarını döndürür. `bean-scopes`, yeni bir `AnnotationConfigApplicationContext` içinde bir singleton, bir `@Scope("prototype")` bean, enjekte edilmiş prototype tutan bir singleton ve `ObjectProvider` tutan bir singleton kaydeder: singleton iki aramada aynıdır, prototype farklıdır, enjekte edilmiş prototype tutucusu içinde donmuştur ve `ObjectProvider.getObject()` her seferinde yeni bir örnek döndürür. `circular-dependency`, `A(B b)` ve `B(A a)` bağlamını refresh eder ve `BeanCurrentlyInCreationException` yakalar, sonra aynı döngüyü `B` içine `@Lazy A` enjekte edilerek refresh eder ve kenarları iki yönde olan iki beanli grafiği döndürür. Her deney iki `GÖZLEMLENEN` not izler: `data.beanGraph` içindeki grafik ve Hesap sekmesindeki kontrol edilen olgular.

| Senaryo id | Tür | Gerçek bağlamın gözlemlediği |
| --- | --- | --- |
| `application-graph` | HAPPY | canlı bağlam düğümler ve kenarlar olarak, modüle ve bean adına göre sıralı, `RaceController` ile `RaceService` dahil ve her bean singleton |
| `bean-scopes` | COMPARE | singleton aynı true, prototype aynı false, enjekte edilmiş prototype aynı true (donmuş), `ObjectProvider` aynı false |
| `circular-dependency` | BREAK | kurucu döngüsü `BeanCurrentlyInCreationException` fırlatır; tek tarafta `@Lazy` bağlamı A'dan B'ye ve B'den A'ya kenarlarla başlatır |

Tanım: [bean-graph.json](../backend/src/main/resources/laboratories/labs/bean-graph.json), Türkçe katman: [bean-graph.tr.json](../backend/src/main/resources/laboratories/labs/i18n/bean-graph.tr.json).
## Kendini Çağırma Tuzağı Lab'ı (Spring Core)

AOP-01 her istekte yeni bir alt bağlamda proxy'lenmiş bir `GreetingService` çalıştırır; düz bir yapılandırma sınıfı `@EnableAspectJAutoProxy` ve `@EnableTransactionManagement` seçeneklerini etkinleştirir, sayan bellek içi bir `AbstractPlatformTransactionManager` kullanılır ve her bağlam sonrasında kapatılır. `external-call` bean üzerinde `inner()` çağırır: bean bir CGLIB AOP proxy'sidir, çağrı `caller`'dan `proxy`'ye, `advice`'e, `target.inner`'a ve geriye doğru ilerler ve `@Around @Audited` advice'i bir kez çalışır. `self-invocation` `this.inner()` çağıran `outer()` metodunu çalıştırır: `inner()` yine yürütülür ama çağrı hedeften hiç ayrılmadığı için advice sayısı 0 kalır. `self-injection-fix` enjekte edilmiş bir `ObjectProvider<GreetingService>` üzerinden kendi proxy'sini alıp `inner()` çağıran `outerViaProxy()` metodunu çalıştırır; advice yeniden bir kez çalışır. `transactional-self-invocation` `this.innerTx()` çağıran `outerTx()` ile proxy üzerinden `innerTx()` çağıran `outerTxViaProxy()` metodunu karşılaştırır: `@Transactional(REQUIRES_NEW)` kendi kendine çağrıda 0 transaction başlatır ve `isActualTransactionActive()` false döner, proxy üzerinden çağrıda ise 1 transaction başlar ve aktif değer true olur. Her deney iki `GÖZLEMLENEN` not izler: `data.calls` içindeki çağrı adımları ve Hesap sekmesindeki kontrol edilen olgular.

| Senaryo id | Tür | Alt bağlamın gözlemlediği |
| --- | --- | --- |
| `external-call` | HAPPY | bean bir CGLIB AOP proxy'sidir; proxy üzerinden çağrı `@Audited` advice'ini bir kez çalıştırır |
| `self-invocation` | BREAK | `this.inner()` proxy'yi ve advice'i atlar (sayı 0) ama `inner()` yine yürütülür |
| `self-injection-fix` | FIX | `ObjectProvider.getObject()` kendi proxy'sini döndürür, böylece `inner()` yeniden advice üzerinden çalışır (sayı 1) |
| `transactional-self-invocation` | COMPARE | `outerTx()` 0 transaction başlatır ve aktif değer false olur; `outerTxViaProxy()` 1 başlatır ve aktif değer true olur |

Tanım: [self-invocation.json](../backend/src/main/resources/laboratories/labs/self-invocation.json), Türkçe katman: [self-invocation.tr.json](../backend/src/main/resources/laboratories/labs/i18n/self-invocation.tr.json).

## MapStruct Üretilmiş Kod Lab'ı (Spring Core)

MAP-01 gerçek MapStruct üretimi `ProductMapperImpl` sınıfını yeni geçici nesneler üzerinde çalıştırır ve hiçbir repository ya da veritabanına dokunmaz. `generated-implementation` `ProductMapper` beanini inceler: katman izleme proxy'si açıldıktan sonra üretilen örnek `ProductMapper` arayüzünü uygulayan düz `ProductMapperImpl` sınıfıdır, bir AOP proxy değildir, `lab-sources/` altında paketlenmiş kaynağında `java.lang.reflect` yoktur ve her eşleme metodu bir `if ( request == null )` kontrolüyle başlar. `update-vs-patch`, `description` değeri `original` olan iki yeni ürünü description alanı null olan bir istekle eşler: `updateEntity` null değerini entity üzerine kopyalar (description null) ama `NullValuePropertyMappingStrategy.IGNORE` taşıyan `patchEntity` `original` değerini korur. `ignored-targets`, `@Mapping(ignore = true)` anotasyonunun `updateEntity` sonrasında `sku` değerini `SKU-1` olarak tuttuğunu ve `toEntity` metodunun `category` alanını null bırakıp null status için `defaultValue` ile `DRAFT` yazdığını gösterir. Her deney `ProductMapperImpl` üzerinde `methodName` alanında mapper metodunu ve `data.mapping` içinde eşleme adımlarını taşıyan bir `GÖZLEMLENEN` not ve Hesap sekmesindeki kontrol edilen olgularla son bir `GÖZLEMLENEN` not izler.

| Senaryo id | Tür | Üretilen mapper'ın gözlemlediği |
| --- | --- | --- |
| `generated-implementation` | HAPPY | bean `ProductMapperImpl`, AOP proxy değil, `java.lang.reflect` yok, üretilen kaynakta `if ( request == null )` kontrolü var |
| `update-vs-patch` | COMPARE | `updateEntity` description değerini null yapar; `patchEntity` `original` değerini korur |
| `ignored-targets` | COMPARE | `sku` `SKU-1` kalır; `toEntity` `category` alanını null bırakır ve status değerini `DRAFT` yapar |

Tanım: [mapstruct-generated.json](../backend/src/main/resources/laboratories/labs/mapstruct-generated.json), Türkçe katman: [mapstruct-generated.tr.json](../backend/src/main/resources/laboratories/labs/i18n/mapstruct-generated.tr.json).

## Özel Doğrulama Lab'ı (Spring Core)

VAL-01 demo istek record'larını uygulamanın gerçek `jakarta.validation.Validator` beani ile doğrular ve hiçbir repository ya da veritabanına dokunmaz. `custom-constraint`, `SkuRequest(abc-1)` ve `SkuRequest(ABC-1234)` isteklerini `@ValidSku` ile doğrular; `SkuValidator` sınıfı `SkuRule` `@Component` bileşenini Spring'in `SpringConstraintValidatorFactory` sınıfı üzerinden alır: `abc-1`, `sku` özelliğinde `ValidSku` kısıtıyla 1 ihlal verir, `ABC-1234` 0 ihlal verir ve doğrulayıcı örneği `SkuRule` beanini aldığını bildirir. `field-only-dates`, `checkIn` 2027-01-10 ve `checkOut` 2027-01-05 tarihlerinde `@NotNull` taşıyan `FieldOnlyBooking` kaydını doğrular: alan kısıtları yalnızca kendi alanını gördüğü için check-out tarihi check-in tarihinden önce olsa bile 0 ihlal raporlanır. `cross-field-dates`, sınıf düzeyinde `@ValidDateRange` taşıyan `RangeCheckedBooking` kaydını doğrular: `DateRangeValidator` iki tarihi karşılaştırır, varsayılan sınıf düzeyi ihlalini devre dışı bırakıp `checkOut` özelliğinde bir ihlal ekler (`propertyPath` `checkOut`, kısıt `ValidDateRange`) ve geçerli aralık 0 ihlal verir. Her deney, çalışan doğrulayıcı (`SkuValidator`, Hibernate Validator'ın `NotNullValidator` sınıfı ya da `DateRangeValidator`) üzerinde `methodName` değeri `isValid` olan ve ihlalleri `data.violations` içinde taşıyan bir `GÖZLEMLENEN` not ile Hesap sekmesindeki kontrol edilen olgularla son bir `GÖZLEMLENEN` not izler.

| Senaryo id | Tür | Gerçek doğrulayıcının gözlemlediği |
| --- | --- | --- |
| `custom-constraint` | HAPPY | `@ValidSku` `abc-1` değerini `sku` üzerinde `ValidSku` ile reddeder, `ABC-1234` değerini kabul eder ve doğrulayıcı `SkuRule` beanini alır |
| `field-only-dates` | BREAK | her tarihteki `@NotNull` check-out tarihi check-in tarihinden önce olan rezervasyonu kabul eder (0 ihlal) |
| `cross-field-dates` | FIX | sınıf düzeyindeki `@ValidDateRange` `checkOut` üzerinde `ValidDateRange` ile 1 ihlal raporlar; geçerli aralık 0 ihlal verir |

Tanım: [custom-validation.json](../backend/src/main/resources/laboratories/labs/custom-validation.json), Türkçe katman: [custom-validation.tr.json](../backend/src/main/resources/laboratories/labs/i18n/custom-validation.tr.json).

## Jackson 3 Varsayılanları Lab'ı (Spring Core)

JKS-01, sınıf yolundaki gerçek sürümde ölçülen Jackson 3 varsayılanlarını Jackson 2 ile karşılaştırır ve hiçbir repository ya da veritabanına dokunmaz. Her deney düz bir `JsonMapper.builder().build()`, Spring Boot'un otomatik yapılandırdığı `JsonMapper` beani ve yalnızca o tek özelliği Jackson 2 varsayılanına ayarlanmış düz bir builder üzerinde yan yana çalışır; özellik durumları `isEnabled(...)` ile okunur ve davranış küçük sabit bir DTO'nun gerçekten serileştirilmesi ya da deserileştirilmesiyle gösterilir. `dates`, `DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS` özelliğinin düz ve Boot için false (ISO-8601 metinleri `{"date":"2026-03-15","instant":"2026-03-15T10:30:00Z"}`) ve Jackson 2 için true (`{"date":[2026,3,15],"instant":1773570600.000000000}`) olduğunu gösterir. `property-order`, `SORT_PROPERTIES_ALPHABETICALLY` özelliğinin düz ve Boot için true (`apple,mango,zebra`) ve Jackson 2 için false (`zebra,apple,mango`) olduğunu gösterir. `null-primitive`, `FAIL_ON_NULL_FOR_PRIMITIVES` özelliğinin düz ve Boot için true (`{"count":null}` `MismatchedInputException` fırlatır) ve Jackson 2 için false (`CountHolder[count=0]`) olduğunu gösterir. `trailing-tokens`, `FAIL_ON_TRAILING_TOKENS` özelliğinin düz ve Boot için true (`{"a":1} {"a":2}` `MismatchedInputException`, `{"a":1}x` `StreamReadException` fırlatır) ve Jackson 2 için false (yalnızca `SingleValue[a=1]` okunur) olduğunu gösterir. `unknown-properties`, `FAIL_ON_UNKNOWN_PROPERTIES` özelliğinin düz ve Boot için false (`{"a":1,"extra":2}` `SingleValue[a=1]` verir) ve Jackson 2 için true (`UnrecognizedPropertyException` fırlatır) olduğunu gösterir. `exceptions`, `JacksonException` sınıfının `RuntimeException` sınıfını genişlettiğini ve `IOException` sınıfını genişletmediğini, bozuk JSON'un `tools.jackson.core.exc.UnexpectedEndOfInputException` fırlattığını gösterir. Her deney, çalışan mapper üzerinde üç sonucu `data.results` içinde taşıyan bir `GÖZLEMLENEN` not ve Hesap sekmesindeki kontrol edilen olgularla son bir `GÖZLEMLENEN` not izler.

| Senaryo id | Tür | Gerçek mapperların gözlemlediği |
| --- | --- | --- |
| `dates` | COMPARE | düz ve Boot ISO-8601 metni yazar; Jackson 2 sayısal timestamp yazar |
| `property-order` | COMPARE | düz ve Boot anahtarları alfabetik sıralar (`apple,mango,zebra`); Jackson 2 bildirim sırasını korur (`zebra,apple,mango`) |
| `null-primitive` | COMPARE | düz ve Boot `MismatchedInputException` fırlatır; Jackson 2 `CountHolder[count=0]` üretir |
| `trailing-tokens` | COMPARE | düz ve Boot `{"a":1} {"a":2}` ve `{"a":1}x` için fırlatır; Jackson 2 `SingleValue[a=1]` okur |
| `unknown-properties` | COMPARE | düz ve Boot `extra` alanını yok sayar; Jackson 2 `UnrecognizedPropertyException` fırlatır |
| `exceptions` | COMPARE | `JacksonException` `RuntimeException` sınıfını genişletir; bozuk JSON `UnexpectedEndOfInputException` fırlatır |

Tanım: [jackson3.json](../backend/src/main/resources/laboratories/labs/jackson3.json), Türkçe katman: [jackson3.tr.json](../backend/src/main/resources/laboratories/labs/i18n/jackson3.tr.json).

## Entity Yaşam Döngüsü Lab'ı (Database)

JPA-01, PostgreSQL üzerinde gerçek `EntityManager` beani ile dört deney çalıştırır; her deney bir `TransactionTemplate` içinde çalışır ve sonunda `status.setRollbackOnly()` çağırır, böylece geride hiçbir `lab_jpa_note` satırı kalmaz ve hiçbir repository ya da `save()` çağrısı kullanılmaz. `persist-flush`, `LabNote("original")` oluşturur: `contains` `persist` öncesinde false, `persist` sonrasında true döner ve id değeri `flush` sonrasında atanır. `detach-merge` persist ve flush eder, örneği detach eder, detached nesne üzerinde başlığı `changed` yapar, flush eder ve satırı yeniden bulur: başlık hala `original` değeridir (BREAK; detached değişiklik hiçbir zaman flush edilmez); sonra `merge(detached)` farklı bir yönetilen örnek döndürür (`contains(returned)` true, `contains(detached)` false) ve flush, clear ve find sonrasında başlık `changed` olur (FIX). `dirty-checking`, persist ve flush sonrasında version 0 okur, managed entity üzerinde `setTitle("changed")` çağırır ve yeniden flush eder: dirty checking UPDATE ifadesini çalıştırır ve `save()` çağrısı olmadan version 1 olur. `remove`, entity değerini persistence context dışına çıkarır (`contains` false) ve flush sonrasında id ile `find` null döner. Her yaşam döngüsü adımı `EntityLifecycleLabServiceImpl` üzerinde bir `GÖZLEMLENEN` not kaydeder; `data.lifecycle` birikimli `steps` (`seq`, `operation`, `state`, `contains`, `id`, `note`) ve `current` taşır; son `GÖZLEMLENEN` not Hesap sekmesindeki kontrol edilen olguları içerir.

| Senaryo id | Tür | Gerçek EntityManager'ın gözlemlediği |
| --- | --- | --- |
| `persist-flush` | HAPPY | `persist` öncesinde transient (`contains` false), sonrasında managed (`contains` true), `flush` sonrasında id atanmış |
| `detach-merge` | BREAK | detached entity üzerindeki değişiklik flush sırasında kaybolur (başlık `original` kalır); `merge` farklı bir yönetilen örnek döndürür ve başlık `changed` olur |
| `dirty-checking` | HAPPY | persist ve flush sonrasında version 0; managed `setTitle` `save()` olmadan UPDATE ve version 1 flush eder |
| `remove` | HAPPY | `remove` sonrasında `contains` false; flush sonrasında `find` null döner |

Tanım: [entity-lifecycle.json](../backend/src/main/resources/laboratories/labs/entity-lifecycle.json), Türkçe katman: [entity-lifecycle.tr.json](../backend/src/main/resources/laboratories/labs/i18n/entity-lifecycle.tr.json).



## N+1 Sorgu Lab'ı (Database)

JPA-02, başlangıçta yüklenen 100 `lab_n1_order` satırını ve 200 `lab_n1_order_line` satırını salt okunur bir `TransactionTemplate` içinde yükler ve PostgreSQL sürücüsüne gerçekte ulaşan SQL ifadelerini sayar. Sayım Learning Trace Engine kaynağından gelir: `JdbcTraceListener` datasource-proxy üzerinden her ifade için bir `SQL` olayı kaydeder, `TraceRecorder` isteğin SQL sayacını artırır ve `TraceSqlCounter` bu sayacın deney öncesi ve sonrası farkını alır; böylece hiçbir sayı sabit kodlanmaz ve başlangıç satırları değişmez. `naive-loop`, `SELECT o FROM LabOrder o ORDER BY o.id` çalıştırır ve döngüde her lazy `lines` koleksiyonuna dokunur: 101 ifade (1 + 100, BREAK). `join-fetch`, `SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines ORDER BY o.id` kullanır: 1 ifade. `entity-graph`, `@EntityGraph(attributePaths = "lines")` taşıyan bir Spring Data repository metodu çağırır: 1 ifade. `batch-size`, yalnızca kendi transactionı için `Session.setFetchBatchSize(25)` çağırır ve lazy eşleme ile global ayarları değiştirmez: 1 + ceil(100 / 25) = 5 ifade. `dto-projection`, `SELECT new ...OrderLineCount(o.id, count(l)) ... GROUP BY o.id ORDER BY o.id` constructor expression sorgusunu çalıştırır: hiç entity yüklemeden 1 ifade, 100 satır ve sayılan 200 satır. Her deney `NPlusOneLabServiceImpl` üzerinde `data.queries` (`strategy`, `statements`, en çok ilk üç SQL metni 300 karaktere kısaltılmış `sample`) taşıyan bir `GÖZLEMLENEN` not ve Hesap sekmesinde kontrol edilen olguları (`SQL statements`, `orders loaded` 100, `order lines loaded` 200) taşıyan son bir `GÖZLEMLENEN` not kaydeder.

| Senaryo id | Tür | Gerçek izin kaydettiği |
| --- | --- | --- |
| `naive-loop` | BREAK | döngüdeki lazy koleksiyon: 100 sipariş ve 200 satır için 1 + 100 = 101 SELECT ifadesi |
| `join-fetch` | FIX | `DISTINCT` ile `LEFT JOIN FETCH o.lines`: 100 sipariş ve 200 satır için 1 ifade |
| `entity-graph` | FIX | `@EntityGraph(attributePaths = "lines")` repository metodu: 1 ifade |
| `batch-size` | FIX | `Session.setFetchBatchSize(25)`: 1 sipariş sorgusu + 4 `IN` grubu = 5 ifade |
| `dto-projection` | FIX | `GROUP BY` ile `OrderLineCount` constructor expression: 1 ifade, 100 satır, 200 satır sayımı, entity yok |

Tanım: [n-plus-one.json](../backend/src/main/resources/laboratories/labs/n-plus-one.json), Türkçe katman: [n-plus-one.tr.json](../backend/src/main/resources/laboratories/labs/i18n/n-plus-one.tr.json).

## Dinamik Sorgu Oluşturucu Lab'ı (Database)

SPEC-01, deterministik kategori, fiyat, stok ve ada sahip 60 `lab_spec_product` satırını yükler (Flyway `V7`, birincil anahtar dışında indeks yok) ve bilinçli olarak filtrelenemeyen bir `internal_cost` kolonu içerir. Sealed `FilterNode` ağacı (AND / OR / NOT / EQ, GT, GTE, LT, LTE ve LIKE karşılaştırmaları) `FieldAllowlist` ile doğrulanır ve `SpecificationBuilder` tarafından özyinelemeli olarak Spring Data JPA `Specification` değerine dönüştürülür; `FilterRenderer` ağacı iz için yazdırır ve `NativeSqlRenderer` aynı ağacı değerleri bağlanmış parametreli native SQL olarak üretir. Her deney salt okunur bir `TransactionTemplate` içinde çalışır. `and-filter`, `AND(category = BOOKS, price >= 30.00)` filtresini çalıştırır: 1 SQL ifadesi ve 13 eşleşen satır. `or-tree`, iç içe `AND(OR(category = BOOKS, price < 15.00), NOT(name LIKE %Java%))` ağacını çalıştırır: 1 ifade ve 22 satır. `rejected-field`, `internalCost` alanını kullanır: izin listesi herhangi bir Specification ya da SQL kurulmadan onu `RejectedFieldException` ile reddeder, bu yüzden 0 SQL ifadesi çalışır. `page-vs-slice`, aynı filtreyi 5 lik sayfa boyutuyla çalıştırır: `Page` 2 ifade (select + count), `Slice` 1 ifade (boyut + 1 satırlık select) çalıştırır. `explain`, filtreyi `(category = ? AND price >= ?)` olarak üretir, native count (13 satır) ve bağlı parametrelerle `EXPLAIN (FORMAT JSON)` çalıştırır; 2 ifadede `lab_spec_product` üzerinde `Seq Scan` bildirir. Beklenen eşleşme sayıları Specification tekrar çalıştırılmadan, 1 ile 60 arası id değerleri için seed formülünden Java tarafında hesaplanır.

| Senaryo id | Tür | Gerçek izin kaydettiği |
| --- | --- | --- |
| `and-filter` | HAPPY | `AND(category = BOOKS, price >= 30.00)` Specification: 1 ifade, 13 eşleşen satır |
| `or-tree` | HAPPY | iç içe `AND(OR(...), NOT(... LIKE ...))` Specification: 1 ifade, 22 eşleşen satır |
| `rejected-field` | FIX | `internalCost` herhangi bir SQL çalışmadan `FieldAllowlist` tarafından reddedilir: 0 ifade, 0 satır |
| `page-vs-slice` | COMPARE | `Page`: 2 ifade (select + count); `Slice`: 1 ifade (boyut + 1 satır); 13 eşleşme |
| `explain` | HAPPY | parametreli native SQL: `lab_spec_product` üzerinde `Seq Scan` ve 2 ifadede 13 eşleşen satır |

Tanım: [specifications.json](../backend/src/main/resources/laboratories/labs/specifications.json), Türkçe katman: [specifications.tr.json](../backend/src/main/resources/laboratories/labs/i18n/specifications.tr.json).


## Transaction Yayılımı Lab'ı (Database)

TX-01, Spring'in yedi `@Transactional` yayılım türünü PostgreSQL üzerinde gerçek Spring proxy'leri aracılığıyla çalıştırır. Her deney, uygulamanın `DataSource` değeri üzerinde bir `DataSourceTransactionManager` (JDBC savepoint kullanan `NESTED` için `nestedTransactionAllowed` açık) ve iki proxy'li bean taşıyan yeni bir alt bağlam açar (try-with-resources ile kapatılır): `outer` etiketli bir satır yazıp inner beani kendi proxy'si üzerinden çağıran `REQUIRED` metotları taşıyan `OuterTxBean` ve her yayılım türü için bir metodu olan, `inner` etiketli satır yazan ve `TransactionSynchronizationManager.isActualTransactionActive()`, `TransactionStatus.isNewTransaction()` ile `joinedOuter = active && !newTransaction` değerlerini kaydeden `InnerTxBean`. Satırlar, yeni bir UUID run id altında yalnızca lab için olan `lab_tx_event` tablosuna yazılır (Flyway `V8`, `run_id` üzerinde indeks). Proxy'li çağrılar bitince service hayatta kalan etiketleri okur, run id satırlarını her zaman bir `finally` bloğunda siler ve gözlenen transaction durumunu ve rollback sonucunu Spring'in belgelenmiş semantiğiyle karşılaştırır. Her deney `TransactionPropagationLabServiceImpl` üzerinde `data.propagation` taşıyan bir `GÖZLEMLENEN` not ve Hesap sekmesindeki kontrol edilen olguları kaydeder.

| Senaryo id | Tür | Gerçek transaction'ın gözlemlediği |
| --- | --- | --- |
| `required` | COMPARE | inner outer `REQUIRED` transaction'a katılır; outer rollback iki satırı da siler: 0 satır |
| `supports` | HAPPY | outer transaction yok: `SUPPORTS` yeni bir tane başlatmaz (`isActualTransactionActive()` false), INSERT otomatik commit edilir: 1 satır (`inner`) |
| `mandatory` | COMPARE | outer transaction yok: gövde çalışmadan `IllegalTransactionStateException`: 0 satır |
| `requires-new` | FIX | `REQUIRES_NEW` outer transaction'ı askıya alır, kendi satırını commit eder; outer rollback onu korur: 1 satır (`inner`) |
| `not-supported` | COMPARE | `NOT_SUPPORTED` outer transaction'ı askıya alır ve iç INSERT'i otomatik commit eder; outer rollback onu korur: 1 satır (`inner`) |
| `never` | COMPARE | aktif transaction içinde `NEVER` `IllegalTransactionStateException` fırlatır; outer transaction geri alınır: 0 satır |
| `nested` | FIX | `NESTED` bir JDBC savepoint üzerinde çalışır; iç istisna yalnızca iç satırı geri alır ve outer commit eder: 1 satır (`outer`) |

Tanım: [transaction-propagation.json](../backend/src/main/resources/laboratories/labs/transaction-propagation.json), Türkçe katman: [transaction-propagation.tr.json](../backend/src/main/resources/laboratories/labs/i18n/transaction-propagation.tr.json).

## Transaction İzolasyonu Lab'ı (Database)

TX-02, PostgreSQL 18 MVCC üzerinde uygulama `DataSource` değerinden alınan iki JDBC bağlantısı `A` ve `B` ile dokuz izolasyon deneyi çalıştırır; bağlantılar tek bir thread üzerinde sabit bir sırayla iç içe geçirilir (thread ve latch yoktur): iki bağlantı da `autoCommit(false)` ve deneyin izolasyon seviyesini kullanır, `A` değiştirdiği bir satıra `B` dokunmadan önce commit eder ya da geri alır, böylece `B` hiçbir zaman satır kilidini beklemez ve bir `finally` bloğunda iki bağlantı da geri alınır, özgün izolasyon seviyesi ve auto-commit moduna geri getirilir ve kapatılır (try-with-resources), run id satırları da silinir. Satırlar yeni ve yalnızca lab için olan `lab_iso_account` tablosunda tutulur (Flyway `V9`, `run_id` üzerinde indeks, kolonlar `id`, `run_id`, `owner`, `balance`, `on_call`) ve yeni bir UUID run id altında ayrı otomatik commit ifadeleriyle yüklenir. Her deney adım başına `data.isolationStep` taşıyan bir `GÖZLEMLENEN` not (`A reads 100`, `B commits`, ...) ve PostgreSQL'in belgelenmiş izolasyon semantiğine karşı kontrol edilen `data.calculations` taşıyan son bir `GÖZLEMLENEN` not kaydeder; SQLSTATE, neden zinciri yürünerek `SQLException.getSQLState()` değerinden okunur ve hiçbir şey başarısız olmadıysa `none` olarak raporlanır.

| Senaryo id | Tür | PostgreSQL MVCC değerinin gözlemlediği |
| --- | --- | --- |
| `dirty-read` | COMPARE | READ UNCOMMITTED seviyesindeki `A`, `B` 100 değerini commit etmeden 500 değerine günceller: `A` yine 100 okur, kirli okuma yok, `SQLSTATE none` |
| `non-repeatable-read-committed` | BREAK | READ COMMITTED: `A` 100 okur, `B` 200 değerini commit eder, ikinci okuma 200: anomali gözlendi |
| `non-repeatable-read-repeatable` | FIX | REPEATABLE READ: `A` iki kez 100 okur: anomali önlendi |
| `phantom-read-committed` | BREAK | READ COMMITTED: `A` 50 değerinden büyük 2 satır sayar, `B` üçüncü satırı ekleyip commit eder, ikinci sayım 3: hayalet |
| `phantom-read-repeatable` | FIX | REPEATABLE READ: ikinci sayım 2 olarak kalır: hayalet önlendi |
| `lost-update-committed` | BREAK | READ COMMITTED: ikisi de 100 okur, `A` 110 değerini commit eder, `B` 120 yazar: son 120, `A` işleminin +10 değeri kaybolur |
| `lost-update-repeatable` | FIX | REPEATABLE READ: `B` bağlantısının UPDATE ifadesi SQLSTATE 40001 ile başarısız olur ve geri alınır: son 110 |
| `write-skew-repeatable` | BREAK | REPEATABLE READ: iki doktor da 2 sayar, her biri kendini nöbetten çıkarır, iki commit de başarılı olur: son nöbetçi sayısı 0 |
| `write-skew-serializable` | FIX | SERIALIZABLE: `B` UPDATE ya da COMMIT sırasında SQLSTATE 40001 ile başarısız olur: son nöbetçi sayısı 1 |

Tanım: [transaction-isolation.json](../backend/src/main/resources/laboratories/labs/transaction-isolation.json), Türkçe katman: [transaction-isolation.tr.json](../backend/src/main/resources/laboratories/labs/i18n/transaction-isolation.tr.json).

## Transaction Rollback Kuralları Lab'ı (Database)

TX-03, PostgreSQL üzerinde gerçek Spring `@Transactional` proxy'leri aracılığıyla sekiz rollback kuralı deneyi çalıştırır. Her deney, uygulamanın `DataSource` değeri üzerinde bir `DataSourceTransactionManager` ve proxy'li demo bean'ler taşıyan yeni bir alt bağlam açar (try-with-resources ile kapatılır): tek metotlu deneyler için `RollbackTxBean`, `unexpected-rollback` için ise iç bean enjekte edilerek çağrının kendi proxy'sinden geçtiği `RollbackOuterBean` ve `RollbackInnerBean`. Satırlar, yeni bir UUID run id altında mevcut ve yalnızca lab için olan `lab_tx_event` tablosuna yazılır (Flyway `V8`, `run_id` üzerinde indeks): tek metotlu deneyler deney slug'ı etiketli bir satır, `unexpected-rollback` ise `outer` ve `inner` etiketli satırlar yazar. Aktif transaction'a kaydedilen bir `TransactionSynchronization`, `afterCompletion(int status)` değerini kaydeder ve `transaction rolled back` değerini yalnızca `STATUS_ROLLED_BACK` için true olarak bildirir. Proxy'li çağrılar bitince service hayatta kalan etiketleri okur, run id satırlarını her zaman bir `finally` bloğunda siler ve gözlenen sonucu Spring'in belgelenmiş rollback kurallarıyla karşılaştırır. Her deney `TransactionRollbackLabServiceImpl` üzerinde `data.rollback` taşıyan bir `GÖZLEMLENEN` not ve Hesap sekmesindeki kontrol edilen olguları kaydeder.

| Senaryo id | Tür | Gerçek transaction'ın gözlemlediği |
| --- | --- | --- |
| `runtime-exception` | HAPPY | `IllegalStateException` proxy'den çıkar: varsayılan kural geri alır, 0 satır |
| `checked-exception` | BREAK | checked `LabCheckedException` proxy'den çıkar: varsayılan kural COMMIT eder, 1 satır (`checked-exception`) |
| `rollback-for` | FIX | `rollbackFor = LabCheckedException.class` checked exception'ı geri aldırır: 0 satır |
| `no-rollback-for` | COMPARE | `noRollbackFor = IllegalArgumentException.class` runtime exception'ı commit eder: 1 satır (`no-rollback-for`) |
| `caught-inside` | BREAK | `IllegalStateException` metot içinde yakalanır ve proxy'ye hiçbir şey ulaşmaz: commit eder, 1 satır (`caught-inside`) |
| `unexpected-rollback` | BREAK | iç REQUIRED çağrı paylaşılan transaction'ı rollback-only işaretler; yakalayan outer commit `UnexpectedRollbackException` fırlatır: 0 satır |
| `error` | HAPPY | `AssertionError` proxy'den çıkar: varsayılan kural `Error` türünü içerir, bu yüzden geri alır, 0 satır |
| `set-rollback-only` | FIX | mevcut durumda `setRollbackOnly()` commit anında exception olmadan geri alır: 0 satır |

Tanım: [transaction-rollback.json](../backend/src/main/resources/laboratories/labs/transaction-rollback.json), Türkçe katman: [transaction-rollback.tr.json](../backend/src/main/resources/laboratories/labs/i18n/transaction-rollback.tr.json).

## Optimistic Locking Lab'ı (Database)

LK-01, PostgreSQL üzerinde iki kullanıcı `A` ve `B` ile dört optimistic locking deneyi çalıştırır; ikisi de diğeri yazmadan önce `stock` 10 ve `version` 0 değerlerini okur. Satırlar, yeni ve yalnızca lab için olan `lab_lk_stock` tablosunda tutulur (Flyway `V10`, `run_id` üzerinde indeks, sütunlar `id`, `run_id`, `product`, `stock`, `version`) ve her run için taze bir UUID run id ile bir kez yüklenir. Her kullanıcı, uygulamanın JPA `TransactionManager` değeri üzerinde kendi kısa salt okunur `TransactionTemplate` transaction değerinde okur ve detached entity değerini tutar; ardından `A` kendi transaction değerinde `stock - 3` yazar ve commit eder, `B` ise bayat kopyası `stock - 4` değerini kendi transaction değerinde yazar. Her yazma transaction değeri transaction JDBC bağlantısı üzerinde Hibernate `StatelessSession.update` çağırır, böylece Hibernate version içeren `UPDATE ... WHERE id = ? AND version = ?` ifadesini doğrudan gönderir ve 0 etkilenen satır stale-state hatasını fırlatır (Hibernate 7 içinde `EntityManager.merge` değişen detached version değerini yüklenen satırla karşılaştırır ve herhangi bir SQL göndermeden başarısız olur). Aynı tabloyu iki entity paylaşır: `LabUnversionedStock` `version` sütununu `@Version` olmadan salt okunur eşler, `LabVersionedStock` ise onu `@Version` ile eşler. Tüm yazmalardan sonra service son satırı taze bir sorguyla okur, run id satırlarını her zaman bir `finally` bloğunda siler ve gözlenen olguları sabit kodlanmış beklenen değerlerle karşılaştırır. Her adım `OptimisticLockingLabServiceImpl` üzerinde `data.lockingStep` taşıyan bir `GÖZLEMLENEN` not (başarısız `version-sql` adımı ayrıca `data.sql`, `data.versionPredicate` ve `data.rowsUpdated` taşır) ve son bir kontrol notu `data.calculations` kaydeder.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `without-version` | BREAK | `@Version` yok: B UPDATE ifadesi id ile eşleşir ve A değerinin üzerine yazar: son stock 6, version 0, istisna yok, lost update true |
| `with-version` | FIX | `@Version`: A stock 7 version 1 commit eder; B bayat `WHERE id = ? AND version = ?` 0 satırı etkiler ve `OptimisticLockException` ile başarısız olur: son stock 7, version 1 |
| `retry` | FIX | hata sonrası B stock 7 version 1 yeniden okur, `7 - 4 = 3` uygular ve commit eder: son stock 3, version 2, B attempts 2 |
| `version-sql` | COMPARE | B başarısız UPDATE ifadesi boşluk ve büyük küçük harf normalleştirmesinden sonra `version=?` içerir, 0 satırı etkiler: son stock 7, version 1 |

Tanım: [optimistic-locking.json](../backend/src/main/resources/laboratories/labs/optimistic-locking.json), Türkçe katman: [optimistic-locking.tr.json](../backend/src/main/resources/laboratories/labs/i18n/optimistic-locking.tr.json).

## Pessimistic Locking Labı (Database)

LK-02, PostgreSQL üzerinde tek bir thread üzerinde ham JDBC kilit sahibi `A` ve JPA yarışmacısı `B` ile beş pessimistic locking deneyi çalıştırır. Satırlar, yeni ve yalnızca lab için olan `lab_lk_job` tablosunda tutulur (Flyway `V11`, `run_id` üzerinde indeks, sütunlar `id`, `run_id`, `name`, `status`) ve her deney taze bir UUID run id ile beş satır (`job-1` - `job-5`, durum `NEW`) yükler. `A`, uygulamanın `DataSource` değerinden `autoCommit(false)` olan bir bağlantı açar ve düz parametreli `SELECT id FROM lab_lk_job WHERE id = ? FOR UPDATE` ya da `FOR SHARE` ile satırları kilitler, `B` denerken transaction değerini açık tutar; bir `finally` bloğu bağlantıyı geri alır, auto-commit değerini geri yükler ve kapatır. `B`, uygulamanın JPA `TransactionManager` değeri üzerinde `TransactionTemplate` örnekleri içinde `EntityManager.find` çağrısını `LockModeType.PESSIMISTIC_WRITE` ya da `PESSIMISTIC_READ` ile veya bir JPQL sorgusunu `PESSIMISTIC_WRITE` ile ve `jakarta.persistence.lock.timeout` ipucuyla kullanır (Hibernate 7.4 bunu `LockOptions` içine okur; PostgreSQL dialect `PESSIMISTIC_WRITE` için `FOR NO KEY UPDATE OF <alias>` (A değerinin `FOR UPDATE` ve `FOR SHARE` kilidiyle çakışan özel satır kilidi), `PESSIMISTIC_READ` için `FOR SHARE OF <alias>` üretir ve ardından `0` için `nowait`, `-2` için `skip locked` ekler). `lock-timeout`, `B` transaction bağlantısında `SET LOCAL lock_timeout = '200ms'` ve `job-1` üzerinde düz `FOR UPDATE` çalıştırır, bu yüzden `B` en az 150 ms bekler ve SQLSTATE `55P03` ile başarısız olur; `nowait` B değerinin `FOR NO KEY UPDATE` yan tümcesine `nowait` ekler ve hemen `55P03` ile başarısız olur; `skip-locked` `job-1` ve `job-2` satırlarını tutar ve `B` sorgusu limit 3 ile `job-3`, `job-4` ve `job-5` döndürür; `shared-read` `FOR SHARE` tutar, böylece `B` `FOR SHARE OF <alias> NOWAIT` ile başarılı olur ve ayrı `FOR NO KEY UPDATE OF <alias> NOWAIT` transaction değeri `55P03` alır; `after-commit` `A` transaction değerini commit eder ve `B` `FOR NO KEY UPDATE OF <alias> NOWAIT` ile başarılı olur. Hibernate `55P03` hatası `PostgreSQLDialect.causesRollback` rollback olarak işaretlediği için `jakarta.persistence.PessimisticLockException` olarak döner. Hibernate `B` için ürettiği SQL `pessimisticLockingSqlCapture` üzerinden iz SQL olaylarından örneklenir ve her deney adım başına `data.pessimisticStep` taşıyan bir `GÖZLEMLENEN` not, bir temizlik notu ve `data.calculations` taşıyan son bir kontrol notu kaydeder.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `lock-timeout` | COMPARE | `A`, `job-1` satırını `FOR UPDATE` tutar; `B`, `SET LOCAL lock_timeout = '200ms'` ile bekler ve `PessimisticLockException`, SQLSTATE `55P03`, waited >= 150 ms true ile başarısız olur, B tarafından alınan işler none |
| `nowait` | FIX | `B`, `FOR NO KEY UPDATE ... NOWAIT` üretir ve hemen `55P03` ve `PessimisticLockException` ile başarısız olur; B tarafından alınan işler none |
| `skip-locked` | FIX | `A`, `job-1` ve `job-2` satırlarını kilitler; `B`, limit 3 ile `FOR NO KEY UPDATE ... SKIP LOCKED` üretir ve istisna olmadan `job-3`, `job-4` ve `job-5` alır |
| `shared-read` | COMPARE | `A`, `job-1` satırını `FOR SHARE` tutar; `B` `FOR SHARE ... NOWAIT` ile `job-1` alır, ayrı `FOR NO KEY UPDATE ... NOWAIT` transaction değeri `55P03` alır |
| `after-commit` | HAPPY | `A` commit eder ve kilidi bırakır; `B` `FOR NO KEY UPDATE ... NOWAIT` ile başarılı olur ve SQLSTATE none ile `job-1` alır |

Tanım: [pessimistic-locking.json](../backend/src/main/resources/laboratories/labs/pessimistic-locking.json), Türkçe katman: [pessimistic-locking.tr.json](../backend/src/main/resources/laboratories/labs/i18n/pessimistic-locking.tr.json).

## Locking Strategies Labı (Database)

LK-03, aynı lost update yarışını PostgreSQL üzerinde sekiz kilitleme stratejisiyle çalıştırır ve karşılaştırır. Satırlar `V10` migration değerinden gelen mevcut ve yalnızca lab için olan `lab_lk_stock` tablosunu yeniden kullanır (yeni migration yoktur); her deney taze bir UUID run id ile bir satır (product `widget`, stock 10, version 0) yükler ve uygulamanın `DataSource` değerinden `autoCommit(false)` ve stratejinin izolasyon seviyesi ayarlanmış iki JDBC bağlantısı `A` ve `B` açar, ikisini tek thread üzerinde sabit bir sırayla yürütür. Hiçbir şey bir kilit için beklemez: çakışmalar `SELECT ... FOR UPDATE NOWAIT` (SQLSTATE `55P03`), `pg_try_advisory_xact_lock` (false döner) ya da serileştirme hatası (`40001`) ile hemen ortaya çıkar. `no-lock` stock 6 ile biter (lost update true), `atomic-update` iki transaction için `UPDATE lab_lk_stock SET stock = stock - ? WHERE run_id = ? AND stock >= ?` çalıştırır ve 3 ile biter, `optimistic-version` B bayat versioned UPDATE ifadesini (0 satır) reddeder ve 7 kalır, `optimistic-retry` stock 7 version 1 yeniden okur ve 1 yeniden denemeden sonra 3 commit eder, `pessimistic-nowait` A `FOR UPDATE` tutarken B yi `55P03` ile başarısız yapar ve 7 ile biter, `repeatable-read` ve `serializable` B UPDATE ifadesini `40001` ile iptal eder ve 7 ile biter, `advisory-lock` run id değerinden anahtar türetir, B denemesi false döner ve 7 ile biter. `compare` aynı strateji yolunu sekiz stratejinin tamamı için çağırır ve her biri için `<slug> final stock` ve `<slug> B outcome` döndürür. Her adımın çalıştırdığı SQL, `lockingStrategiesSqlCapture` üzerinden iz SQL olaylarından yakalanır; her adım `data.lockingStrategiesStep` taşıyan bir `GÖZLEMLENEN` not kaydeder, ardından bir temizlik notu ve `data.calculations` taşıyan son bir kontrol notu gelir (son stock, B outcome, B SQLSTATE, lost update, B retries, B tarafından güncellenen satır, temizlikten sonra kalan satır 0). İki bağlantı da her zaman geri alınır, sıfırlanır ve kapatılır ve run id satırları bir `finally` bloğunda silinir.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `no-lock` | BREAK | ikisi de 10 okur; A 7 commit eder, B 6 ile üzerine yazar: son stock 6, B committed, SQLSTATE none, lost update true |
| `atomic-update` | FIX | korumalı `UPDATE stock = stock - ?` A sonra B: son stock 3, B committed, B tarafından güncellenen satır 1, lost update false |
| `optimistic-version` | FIX | A stock 7 version 1 commit eder; B bayat `WHERE version = 0` 0 satır günceller: son stock 7, B rejected |
| `optimistic-retry` | FIX | B stock 7 version 1 yeniden okur ve version 1 ile yeniden dener: son stock 3, B committed, B retries 1 |
| `pessimistic-nowait` | FIX | A `SELECT ... FOR UPDATE` tutar; B `FOR UPDATE NOWAIT` SQLSTATE `55P03` ile başarısız olur: son stock 7, B rejected |
| `repeatable-read` | COMPARE | ikisi de REPEATABLE READ altında 10 okur; B UPDATE ifadesi A commit ettikten sonra SQLSTATE `40001` ile başarısız olur: son stock 7, B rejected |
| `serializable` | COMPARE | ikisi de SERIALIZABLE altında 10 okur; B UPDATE ifadesi A commit ettikten sonra SQLSTATE `40001` ile başarısız olur: son stock 7, B rejected |
| `advisory-lock` | FIX | A `pg_try_advisory_xact_lock` true, B false döner ve B hiçbir şey yazmaz: son stock 7, B rejected, SQLSTATE none |
| `compare` | COMPARE | sekiz strateji sırayla: 16 satır (`<slug> final stock`, `<slug> B outcome`), hepsi exact, temizlikten sonra kalan satır 0 |

Tanım: [locking-strategies.json](../backend/src/main/resources/laboratories/labs/locking-strategies.json), Türkçe katman: [locking-strategies.tr.json](../backend/src/main/resources/laboratories/labs/i18n/locking-strategies.tr.json).

## Deadlock Labı (Database)

DB-01, gerçek bir PostgreSQL deadlock durumu oluşturur ve kilit beklemelerini `pg_locks` ile `pg_blocking_pids` üzerinden inceler. Satırlar yeni ve yalnızca lab için olan `lab_dl_account` tablosunda tutulur (Flyway `V12`, `run_id` üzerinde indeks, sütunlar `id`, `run_id`, `name`, `balance`); her deney taze bir UUID run id altında iki satır (`account-1` ve `account-2`, her birinin balance değeri 100) yükler. Runner uygulamanın `DataSource` değerinden üç bağlantı açar: güvenlik ağı olarak `SET LOCAL statement_timeout = '5s'` ve `SET LOCAL lock_timeout = '4s'` ayarlanmış `autoCommit(false)` bağlantıları `A` ve `B`, bir de auto-commit gözlemci. Her backend pid değeri `SELECT pg_backend_pid()` ile okunur. Engelleyen `UPDATE lab_dl_account SET balance = balance - 10 WHERE id = ?` ifadeleri, bir `finally` bloğunda her zaman `shutdownNow` ve `awaitTermination` ile kapatılan iki threadli bir `ExecutorService` üzerinde çalışır; istek thread değeri ise bir oturum gerçekten bekleyene kadar gözlemciden her 20 ms de ve en fazla 3 sn boyunca `SELECT count(*) FROM pg_locks WHERE pid = ? AND NOT granted` sorgusunu yoklar ve future değerlerini 8 sn zaman aşımıyla bekler; `deadlock_timeout` varsayılan 1 sn değerinde bırakılır. Bağlantılar her zaman kapatılır (try-with-resources) ve başarısız transaction değerleri geri alınır. `deadlock` deneyinde A `account-1`, B `account-2` kilidini alır, sonra A worker 1 üzerinde `account-2` de, B worker 2 üzerinde `account-1` de engellenir; PostgreSQL tam olarak bir tarafı SQLSTATE `40P01` ile iptal eder, kurban geri alınır ve hayatta kalan iki güncellemesini de commit eder (son balance toplamı 180, kurban `A ya da B` olarak raporlanır). `consistent-order` deneyinde ikisi de önce `account-1` sonra `account-2` kilidini alır, böylece B A yı bekler ve ikisi de commit eder (0 deadlock, son balance toplamı 160). `blocking-view` deneyinde A `account-1` kilidini tutarken B bekler, gözlemci B nin verilmemiş `pg_locks` satırlarını (`locktype transactionid`, mode `ShareLock`) ve A nın pid değerini içeren `pg_blocking_pids(B)` değerini anlık görüntüler, sonra ikisi de geri alınır (son balance toplamı 200). Her adımın çalıştırdığı SQL, `deadlockSqlCapture` üzerinden iz SQL olaylarından yakalanır; worker thread değerleri yalnızca datasource-proxy SQL ifadelerini kaydetsin diye istek iz bağlamını ödünç alır ve `GÖZLEMLENEN` notlar runner döndükten sonra istek thread değerinde kaydedilir: her adım için `data.deadlockStep`, pid değerleri, `pg_locks` satırları ve engelleyen pid değerlerini taşıyan bir not, ardından bir temizlik notu ve `data.calculations` taşıyan son bir kontrol notu (temizlikten sonra kalan satır 0).

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `deadlock` | BREAK | A `account-1`, B `account-2` kilidini alır, her biri diğer satırda engellenir; PostgreSQL tam olarak birini SQLSTATE `40P01` ile iptal eder: 1 deadlock, 1 commit, 1 rollback, son balance toplamı 180 |
| `consistent-order` | FIX | ikisi de önce `account-1` sonra `account-2` kilidini alır; B A yı bekler, A commit eder, B commit eder: 0 deadlock, 2 commit, son balance toplamı 160 |
| `blocking-view` | COMPARE | A `account-1` kilidini tutar; B locktype `transactionid`, mode `ShareLock` ile bekler; `pg_blocking_pids(B)` A nın pid değerini içerir; ikisi de geri alınır, son balance toplamı 200 |

Tanım: [deadlock.json](../backend/src/main/resources/laboratories/labs/deadlock.json), Türkçe katman: [deadlock.tr.json](../backend/src/main/resources/laboratories/labs/i18n/deadlock.tr.json).

## Execution Plan Labı (Database)

SQL-01, yalnızca lab için olan `lab_plan_order` tablosunda (Flyway `V13`, 20 000 deterministik satır, sütunlar `id`, `order_no`, `customer_id`, `status`, `email`, `amount`, birincil anahtar dışında indeks ve benzersiz kısıt yok) aynı sorgunun indeksten önce ve sonraki gerçek PostgreSQL planını `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` ve bağlı parametrelerle gösterir. Her deney taze bir UUID istek id değeri ve benzersiz bir `lab_plan_idx_<8 hex karakter>` indeks adı alır ve uygulamanın `DataSource` değerinden alınan tek bir bağlantıda `autoCommit(false)` ve `SET LOCAL statement_timeout = 5s` ile çalışır; `finally` bloğu transaction değerini her zaman geri alır, böylece hiçbir indeks kalmaz ve servis sonra `lab_plan_order` üzerindeki `lab_plan_idx_%` indekslerini `pg_indexes` içinde sayar (0). `no-index`: `order_no = ?` sorgusu `ORD-012345` ile 1 satır döndüren bir `Seq Scan` olur. `with-index`: aynı sorgu `CREATE INDEX ... ON lab_plan_order (order_no)` öncesi ve sonrası önce `Seq Scan`, sonra oluşturulan indeksi kullanan `Index Scan` olur, 1 satır, daha düşük kök `Total Cost` (önceki ve sonraki maliyet bilgilendirici raporlanır). `low-selectivity`: `status` üzerinde bir indeks oluşturulur ve `status = NEW` 20 000 satırın 19 000 tanesiyle (yaklaşık yüzde 95, çünkü tohumlama her 20 id değerinde 1 000 `PAID` satırı bırakır) eşleşir; planlayıcı oluşturulan indeksi yok sayar ve 19 000 satır döndüren `Seq Scan` değerini korur, aynı geri alınan transaction içinde `SET LOCAL enable_seqscan = off` zorlanan indeks planının daha yüksek bir toplam maliyete sahip olduğunu gösterir (`index plan would cost more` true, iki maliyet de bilgilendirici). `function-on-column`: `email` üzerindeki indeks `lower(email) = ?` sorgusu tarafından `user12345@example.test` ile kullanılmaz (`Seq Scan`, 1 satır). `expression-index`: `lower(email)` üzerindeki indeks aynı sorgu tarafından kullanılır (herhangi bir düğüm oluşturulan indeksin adını taşır, bu yüzden `index used` exact iken `Index Scan` ya da `Bitmap Heap Scan` düğüm türü bilgilendiricidir), 1 satır, daha düşük kök `Total Cost`. Her adımın çalıştırdığı SQL, iz SQL olaylarından `planSqlCapture` üzerinden yakalanır; her adım, verisinde planı girintili okunabilir metin satırları ve çalışma süresini yalnızca ms olarak verisinde taşıyan bir `OBSERVED` nottur, ardından bir rollback notu ve `data.calculations` taşıyan son bir kontrol notu gelir.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `no-index` | BREAK | birincil anahtar dışında indeks yok: `Seq Scan`, 1 satır, indeks kullanıldı false |
| `with-index` | FIX | `CREATE INDEX ... (order_no)`: oluşturulan indeksi kullanan `Index Scan`, 1 satır, daha düşük toplam maliyet |
| `low-selectivity` | COMPARE | `status = NEW` için `status` indeksi yok sayılır (20 000 satırın 19 000 tanesi eşleşir): `Seq Scan`, 19 000 satır, indeks kullanıldı false; zorlanan indeks planı daha pahalıdır |
| `function-on-column` | COMPARE | `email` üzerindeki indeks `lower(email) = ?` tarafından kullanılmaz: `Seq Scan`, 1 satır, indeks kullanıldı false |
| `expression-index` | FIX | `CREATE INDEX ... (lower(email))`: oluşturulan indeks kullanılır, 1 satır, daha düşük toplam maliyet |

Tanım: [execution-plan.json](../backend/src/main/resources/laboratories/labs/execution-plan.json), Türkçe katman: [execution-plan.tr.json](../backend/src/main/resources/laboratories/labs/i18n/execution-plan.tr.json).

## Open-in-View Labı (Database)

NEW-02, servis transactionı bittikten sonra görünümde bir lazy ilişkiye dokunulduğunda `spring.jpa.open-in-view` (OSIV) ayarının neyi değiştirdiğini gösterir. Uygulama `open-in-view: false` ayarını korur ve her deney yeni migration olmadan JPA-02'nin salt okunur `lab_n1_order` (100 sipariş) ve `lab_n1_order_line` (sipariş başına 2 satır) tablolarını yeniden kullanır. Servis aşaması, `@Transactional(readOnly = true)` metotları Spring proxy üzerinden çalışan ayrı `OpenInViewOrderReader` bean'idir, böylece metot dönünce transactionı biter. "Açık" durumlar deneyi programlı çağrılan Spring'in gerçek `OpenEntityManagerInViewInterceptor` bileşeniyle sarar: `setEntityManagerFactory`, `RequestContextHolder` içindeki geçerli istekten kurulan `ServletWebRequest` üzerinde `preHandle(webRequest)` ve `finally` bloğunda `afterCompletion(webRequest, null)`; böylece hiçbir EntityManagerHolder bağlı kalmaz. Görünüm aşaması transaction dışında çalışan düz koddur, `TransactionSynchronizationManager.isActualTransactionActive()` değerini (her zaman false) kaydeder ve `order.getLines().size()` ile her satırın product değerine dokunur. Eşleme LAZY bir `@OneToMany` olup `@BatchSize`, `@Fetch(SUBSELECT)` ve `hibernate.default_batch_fetch_size` yoktur, bu yüzden batch fetching uygulanmaz. SQL, `openInViewSqlCounter` üzerinden iz SQL olaylarından servis ve görünüm aşamaları için ayrı ayrı sayılır. `osiv-off`: reader 1 numaralı siparişi yükler (1 SELECT) ve görünüm 0 görünüm SQL ve okunan 0 satırla `LazyInitializationException` fırlatır. `osiv-on`: interceptor EntityManager değerini açık tutar ve görünüm 2 satır için 1 gizli SELECT çalıştırır. `osiv-on-list`: reader 1..10 siparişlerini tek sorguda yükler ve görünüm 20 satır için (sipariş başına bir tane) 10 gizli SELECT çalıştırır. `fetch-join`: OSIV kapalı, reader `SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines WHERE o.id BETWEEN :from AND :to ORDER BY o.id` çalıştırır (1 SELECT, 10 sipariş, 20 satır) ve görünüm 20 satırın tamamını 0 SQL ile okur. Her deney servis ve görünüm aşamaları için GÖZLEMLENEN notlar ve `data.calculations` taşıyan son bir kontrol notu kaydeder; "EntityManager left bound" her yerde false olur.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `osiv-off` | BREAK | OSIV kapalı: görünümde `LazyInitializationException`, service SQL 1, view SQL 0, okunan satır 0 |
| `osiv-on` | COMPARE | OSIV açık: görünüm 2 satır için 1 gizli SELECT çalıştırır, transaction active in view false |
| `osiv-on-list` | COMPARE | 10 siparişle OSIV açık: görünüm 20 satır için 10 gizli SELECT çalıştırır |
| `fetch-join` | FIX | OSIV kapalı, `LEFT JOIN FETCH` + `DISTINCT`: 1 service SQL ile 10 sipariş ve 20 satır, view SQL 0 |

Tanım: [open-in-view.json](../backend/src/main/resources/laboratories/labs/open-in-view.json), Türkçe katman: [open-in-view.tr.json](../backend/src/main/resources/laboratories/labs/i18n/open-in-view.tr.json).
## ddl-auto Labı (Database)

NEW-03, Hibernate `spring.jpa.hibernate.ddl-auto=update` ile Flyway aynı şemayı PostgreSQL üzerinde yönetirken ne olduğunu gösterir. Uygulama Flyway etkinken `spring.jpa.hibernate.ddl-auto: validate` ayarını korur ve Flyway V14 yalnızca laba özel salt okunur `lab_ddl_customer` tablosunu (`id BIGINT PRIMARY KEY`, `name VARCHAR(40) NOT NULL`, Ada ve Linus satırlarıyla) ekler. Lab eşlemeleri `@Entity` taşımayan düz POJO sınıfları olup (her eşleme biçimi için bir sınıf) yalnızca `labs-ddl/*.orm.xml` kaynaklarıyla eşlenir (asla `META-INF/orm.xml` değil) ve uygulama `DataSource` değeri, PostgreSQL dialecti ve `hibernate.hbm2ddl.auto=none` ayarlı ayrı bir Hibernate 7.4 `StandardServiceRegistry` içine yüklenir, `finally` bloğunda yok edilir; ana persistence unit metamodeli POJO sınıfını asla içermez. Update DDL ifadeleri bellekte yazan yalnızca `SCRIPT` hedefli bir `TargetDescriptor` ile `SchemaManagementTool` ve `SchemaMigrator` üzerinden üretilir, böylece Hibernate hiçbir DDL çalıştırmaz; DDL uygulayan tek deney `flyway-conflict`, tek JDBC bağlantısında `autoCommit(false)`, `SET LOCAL statement_timeout = '5s'` ve `SET LOCAL lock_timeout = '2s'` ile çalışır ve `finally` bloğunda her zaman geri alınır. Her istek `information_schema.columns` tablosunu yeniden okur ve `lab_ddl_customer` tablosunun tam olarak `id` ve `name` sütunlarına sahip olduğunu kontrol eder.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `update-script` | COMPARE | v2 eşlemesi `nickname varchar(60)` ekler: 1 üretilen ifade, hiçbir şey düşürülmez ya da değiştirilmez, şema değişmez |
| `rename-trap` | BREAK | v3 eşlemesi `full_name ... not null` ekler ve `name` sütununu asla düşürmez; şema değişmez |
| `flyway-conflict` | BREAK | Geri alınan transaction içinde update DDL uygulanır, yinelenen Flyway ALTER SQLSTATE `42701` ile başarısız olur, nickname kelimesinden söz eden geçmiş satırı 0 |
| `validate` | FIX | `SchemaManagementException` nickname sütunundan söz eder; validate 40 değerinden 100 değerine uzunluk değişimini yok sayar, update ise bir ALTER üretir |

Tanım: [ddl-auto.json](../backend/src/main/resources/laboratories/labs/ddl-auto.json), Türkçe katman: [ddl-auto.tr.json](../backend/src/main/resources/laboratories/labs/i18n/ddl-auto.tr.json).
## Foreign Key Index Labı (Database)

NEW-04, PostgreSQL'in bir foreign key kısıtının child tarafında indeks oluşturmadığını gösterir. Flyway `V15` yalnızca laba özel `lab_fk_parent` (1 000 satır, id 1..1000) ve `lab_fk_child` (50 000 satır, `parent_id = ((i - 1) % 500) + 1`, `lab_fk_child_parent_fk` kısıtı, yalnızca `id` üzerinde birincil anahtar, `parent_id` üzerinde indeks yok, iki tablo da analiz edildi) tablolarını ekler, böylece yalnızca parent 1..500 childa sahiptir ve parent 501..1000 childsızdır. Her deney uygulamanın `DataSource` değerinden JDBC bağlantılarıyla `autoCommit(false)`, `SET LOCAL statement_timeout = '5s'` ve `SET LOCAL lock_timeout = '2s'` ile çalışır, `DELETE` öncesi ve sonrası `SELECT seq_scan, COALESCE(idx_scan, 0) FROM pg_stat_xact_user_tables WHERE relname = 'lab_fk_child'` okur ve olmayan satır ya da null sayacı 0 kabul eder; `finally` bloğu her transactionı her zaman geri alır ve `autoCommit` değerini geri yükler. `no-index`: 501 ile `DELETE FROM lab_fk_parent WHERE id = ?` child `seq_scan` farkı 1, `idx_scan` farkı 0 ve silinen satır 1 verir. `with-index`: aynı transaction içinde `CREATE INDEX lab_fk_idx_<8 hex karakter> ON lab_fk_child(parent_id)` ve aynı silme `seq_scan` farkı 0, `idx_scan` farkı 1 ve silinen satır 1 verir. `batch-delete`: iki ayrı geri alınan transaction `DELETE FROM lab_fk_parent WHERE id BETWEEN ? AND ?` ile parent 501..520 yi siler; indeks yokken satır başına RI triggerı `seq_scan` farkı 20, `idx_scan` farkı 0 ve silinen satır 20, ikinci transactionda oluşturulan indeksle `seq_scan` farkı 0, `idx_scan` farkı 20 ve silinen satır 20 verir. `find-missing`: `pg_constraint` (`contype = 'f'`) ve `pg_index` üzerinde salt okunur katalog sorgusu baştaki FK sütunu ya da sütunları geçerli herhangi bir indeksin baştaki sütunlarıyla eşleşmeyen `lab_fk_%` tablolarındaki foreign keyleri döndürür, tam olarak tek satır: `lab_fk_child`, `lab_fk_child_parent_fk`, `parent_id`. Rollback sonrasında servis `JdbcTemplate` üzerinden `lab_fk_parent` tablosunun hala 1 000 satır, `lab_fk_child` tablosunun hala 50 000 satır tuttuğunu ve `pg_indexes` içinde hiçbir `lab_fk_idx_%` indeksinin olmadığını kontrol eder ve her deneyde `rows unchanged after request` true değerini raporlar. Her adımın çalıştırdığı SQL, `fkIndexSqlCapture` üzerinden iz SQL olaylarından yakalanır; her adım `data.fkStep`, yakalanan SQL, öncesi ve sonrası child sayaçları, farkları ve silinen satırları (ya da katalog sorgusunun eksik satırlarını) taşıyan bir `OBSERVED` nottur; ardından bir rollback notu ve `data.calculations` taşıyan bir kontrol notu gelir.

| Senaryo id | Tür | PostgreSQL ne gözlemledi |
| --- | --- | --- |
| `no-index` | BREAK | `parent_id` üzerinde indeks yokken childsız parent 501 DELETE: child `seq_scan` farkı 1, `idx_scan` farkı 0, silinen satır 1 |
| `with-index` | FIX | transaction içinde `CREATE INDEX ... (parent_id)`: child `seq_scan` farkı 0, `idx_scan` farkı 1, silinen satır 1 |
| `batch-delete` | COMPARE | indeks yokken 20 childsız parent silme: `seq_scan` farkı 20, `idx_scan` farkı 0; indeksle: `seq_scan` farkı 0, `idx_scan` farkı 20; her birinde silinen satır 20 |
| `find-missing` | COMPARE | `pg_constraint` ve `pg_index` üzerinde katalog sorgusu: 1 satır, `lab_fk_child`, `lab_fk_child_parent_fk`, `parent_id` |

Tanım: [fk-index.json](../backend/src/main/resources/laboratories/labs/fk-index.json), Türkçe katman: [fk-index.tr.json](../backend/src/main/resources/laboratories/labs/i18n/fk-index.tr.json).

## Refresh Token Rotasyonu Labı (Security)

SEC-01, Flyway V16 ile oluşturulan yalıtılmış `lab_sec_refresh_token` tablosunu kullanır. Yanıtlar ve izler tokenların maskelenmiş başlangıçlarını gösterir.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `rotation` | T1 ve T2 ROTATED olur, T3 ACTIVE kalır. T3, T2 üzerinden T1’e bağlıdır. |
| `reuse-detection` | T1’in tekrar kullanılması iki aile satırını iptal eder. T2, REVOKED sonucuyla reddedilir. |
| `expired` | T1, EXPIRED sonucunu verir ve ACTIVE durumundaki tek satır olarak kalır. |
| `concurrent-rotation` | C, B’nin onayını bekler. B bir satırı günceller. PostgreSQL ACTIVE koşulunu yeniden denetler ve C sıfır satırı günceller. Kazananın alt tokenı etkin kalır. |

İlk üç senaryo işlemi geri alır. Yarış, başlangıç kaydını ve kazanan işlemi onaylar, ardından aileyi onaylanan bir temizlik işlemiyle siler. Her senaryo yeni bir bağlantıda ailesine ait satır kalmadığını doğrular.

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/refresh-token.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/refresh-token.tr.json).

## İzin Matrisi Labı (Security)

SEC-02, gerçek `role`, `permission` ve `role_permission` satırlarından ve gerçek `@PreAuthorize` kurallarından oluşturulan salt okunur bir rol/yetki matrisidir. Hiçbir satır yazmaz ve yeni migration eklemez; yalnızca rol ve yetki kodlarını okur, kullanıcıları asla okumaz.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `role-permissions` | 8 rol × 14 yetki, 47 true hücre. SUPER_ADMIN 14 yetkinin tamamına sahiptir; GUEST yalnızca PRODUCT_READ yetkisine sahiptir. |
| `endpoint-access` | 9 gerçek `@PreAuthorize` uç noktası × 8 rol. MANAGER, `DELETE /api/v1/products/{id}` dışındaki tüm uç noktaları çağırabilir; reset uç noktası `ROLE_` yetkisiyle verilir. |
| `role-vs-authority` | ADMIN için `hasRole('ADMIN')` ve `hasAuthority('ROLE_ADMIN')` true, `hasAuthority('ADMIN')` false olur; GUEST için dört ifade de false olur. |

Her deney iki GÖZLEMLENEN not kaydeder: gözlemlenen matris `data.matrix` içinde (`title`, `rowHeader`, `columns` ve boolean hücreli `rows`), denetlenen olgular ise `data.calculations` içinde. Tüm değerler Spring Security'nin `DefaultMethodSecurityExpressionHandler` sınıfıyla gerçek JWT yetkileri için çalışma zamanında hesaplanır; hiçbir controller metodu çağrılmaz. Her istek sıfır satırın değiştiğini doğrular.

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/permission-matrix.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/permission-matrix.tr.json).

## Kullanıcı Yönetimi Labı (Security)

SEC-03, Flyway V17 ile lab tablolarına ADMIN, MANAGER ve VIEWER rollerini ekler. Her istek yeni bir çalıştırma kimliğiyle kendi kullanıcılarını ekler. Önceki ve sonraki matrisleri, her işlem için bir denetim kararını ve sonuçların doğrulandığı notu kaydeder.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `assign-role` | Alice, Dave'e MANAGER rolünü verir. Bir izin kararı kaydedilir. |
| `privilege-escalation` | Bob'un kendisine ve Carol'a ADMIN verme girişimleri reddedilir. Dave'e VIEWER vermesine izin verilir. Üç denetim kaydı oluşur. |
| `last-admin-guard` | Alice, Erin'in ADMIN rolünü kaldırır. Erin, Alice'in rolünü kaldırmaya çalışınca LAST_ADMIN alır. İki denetim kaydı oluşur ve Alice ADMIN olarak kalır. |
| `self-lockout` | Alice kendi ADMIN rolünü kaldırmaya çalışınca SELF_LOCKOUT alır. Bir denetim kaydı oluşur ve Alice ADMIN olarak kalır. |

Yarışta iki READ COMMITTED işlemi, çalıştırmanın ADMIN üyeliklerini `SELECT FOR UPDATE` ile kullanıcı adı sırasına göre kilitler. Gözlemci, ilk işlem tamamlanmadan önce ikincisinin beklediğini doğrular. İkinci işlem kalan üyeliği görür ve kaldırmayı reddeder. Geri alma veya kalıcı temizleme sonrasında yeni alınan bir bağlantı, çalıştırmaya ait kullanıcı ve denetim satırı kalmadığını doğrular.

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/user-admin.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/user-admin.tr.json).

## Güvenlik Senaryoları Labı (Security)

SEC-04 bellekte yirmi kontrol çalıştırır. Her deney, beklenen ve gözlemlenen kararları bir matriste gösterir ve beş hesaplamayı son doğrulama notuna ekler.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `jwt` | NimbusJwtDecoder geçerli HS256 tokenını kabul eder. Süresi dolmuş, yanlış anahtarla imzalanmış, imzasız ve yanlış yayıncılı tokenları reddeder. |
| `password` | Yetki devreden kodlayıcı öneke göre kodlayıcı seçer ve {noop} değerini yükseltmeyi önerir. BCrypt 73 baytlık girdiyi kodlarken reddeder; bu girdi ilk 72 baytının hash'iyle eşleşir. |
| `url-matching` | Eşleştirici sondaki eğik çizgiyi, harf büyüklüğünü ve HTTP metodunu ayırt eder. Güvenlik duvarı kodlanmış yolu reddeder. |
| `cors-csrf` | CORS işleyicisi kaynağı ve ön kontrol metodunu denetler. Sabit süreli karşılaştırma yanlış CSRF tokenını algılar. |

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/security-playground.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/security-playground.tr.json).

## Kaba Kuvvet ve Hız Sınırlama (Security)

SEC-05, bellekte yeni durum ve sabit bir saatle dört deney çalıştırır. İz, gözlemlenen karar matrisini ve doğrulanan hesaplamaları içeren son notu gösterir.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `lockout` | Beş yanlış parola BadCredentialsException üretir. Doğru parola kilit sırasında LockedException üretir, 15 dakika ve bir saniye sonra kabul edilir ve hata sayacı sıfırlanır. |
| `token-bucket` | Başta beş, iki saniye sonra iki istek geçer. Reddedilen istekler HTTP 429 ve bir saniyelik Retry-After bildirir. |
| `distributed` | Her kullanıcı adı için bir hata canlandırılır. Kullanıcı sınırı hiçbir denemeyi engellemez, IP sınırı altıncı denemeden itibaren beş denemeyi engeller. |
| `user-enumeration` | DAO sağlayıcısı hem yanlış parola hem de bilinmeyen kullanıcı için BadCredentialsException üretir ve PasswordEncoder.matches metodunu bir kez çağırır. |

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/rate-limit.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/rate-limit.tr.json).

## OWASP Güvensiz Lab (Security)

SEC-06, dört OWASP açığını düzeltmeleriyle yan yana çalıştırır. Lab yalnızca `unsafe-lab` profili `lab.unsafe-lab.enabled=true` ayarladığında vardır; örneğin yerel makinede `--spring.profiles.active=education,unsafe-lab`. Canlı demo `public-demo` ile çalıştığı için uç nokta 404 döner ve lab katalogda görünmez. `unsafe-lab`, `public-demo` ya da `prod` ile birlikte açılırsa uygulama başlamaz.

Saldırı girdisi lab'in seçtiği sabit bir değerdir. Sorgular sahte `lab_sec_unsafe_*` satırlarında salt okunur transaction içinde çalışır ve geri alınır. Path traversal klasörü geçicidir ve her istekten sonra silinir.

| Deney | Gözlemlenen davranış |
| --- | --- |
| `sqli` | `nobody' OR '1'='1` ile birleştirilmiş sorgu tohumlanmış üç satırın hepsini döndürür. PreparedStatement hiçbirini döndürmez. |
| `idor` | Yalnızca id ile arama Bob'un siparişini Alice'e döndürür. Sahip denetimi hiçbir satır döndürmez ve 404 olarak bildirilir. |
| `mass-assignment` | `{"username":"mallory","role":"ADMIN"}` gövdesini varlığa bağlamak rolü ADMIN yapar. İzin listeli record USER rolünü korur. Jackson 3 bilinmeyen özellikleri varsayılan olarak yok sayar. |
| `path-traversal` | `base.resolve("../secret.txt")` public klasörünün dışındaki bir dosyayı okur. Normalize edip `startsWith(base)` denetlemek bunu reddeder. |

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/unsafe-lab.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/unsafe-lab.tr.json).

## OAuth2 ve OpenID Connect (Security)

SEC-07 yerel bir Keycloak realm’iyle çalışır. [Yerel kurulum adımlarını](../docker/keycloak/README.md)
izleyin ve backend’i `--spring.profiles.active=education,keycloak` ile başlatın. Canlı demoda lab
katalogda görünmez ve uç nokta 404 döner. Lab `public-demo` veya `prod` ile etkinleştirilirse
uygulama başlamaz.

| Deney | Gözlem |
|---|---|
| `discovery` | Sağlayıcı üstverisini, JWKS adresini, yetki akışlarını ve PKCE yöntemlerini yayımlar. |
| `client-credentials` | Lab, RS256 hizmet jetonunu sağlayıcının JWKS anahtarlarıyla doğrular ve maskelenmiş jetonu gösterir. |
| `role-mapping` | Spring, iki sahte yerel kullanıcı için yönetici ve görüntüleyici rollerini değerlendirir. |
| `pkce` | Çevrimdışı S256 denetimi RFC 7636 sonucunu yeniden üretir ve yeni verifier değerinin biçimini doğrular. |

Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/oidc.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/oidc.tr.json).

## JWKS ve İmzalama Anahtarı Rotasyonu (Security)

SEC-08, bellekte yeni 2048 bit RSA anahtarları üretir. Canlı katalog dört deneyi `GET /api/v1/labs/security/jwks/{experiment}` üzerinden çalıştırır.

| Deney | Gözlem |
|---|---|
| `public-key-set` | Yayımlanan küme RSA'nın açık anahtar alanlarını içerir. Jetonu yalnızca eşleşen açık anahtar doğrular. |
| `rotation` | Geçiş süresince K1 ve K2 jetonları doğrulanır. Doğrudan K2'ye geçiş, süresi dolmamış bir K1 jetonunu reddeder. |
| `jwks-cache` | Bilinen anahtarla üç doğrulama için küme bir kez getirilir. Yeni kid bir ek getirmeyi tetikler. Hız sınırı, aynı zaman aralığındaki on iki ek yenilemeyi engeller. |
| `algorithm-confusion` | Yalnızca RS256'ya izin veren kod çözücü sağlam RS256 jetonunu kabul eder. HS256 jetonunu, imzasız JWT'yi ve içeriği değiştirilmiş jetonu reddeder. |

Geçiş süresini en az azami jeton ömrü ile azami JWKS önbellek süresinin toplamı kadar planlayın. Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/jwks-rotation.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/jwks-rotation.tr.json).

## Görev Zamanlama Merkezi (Arka Plan ve Önbellekleme)

SCH-01 deneylerine `GET /api/v1/labs/scheduling/{experiment}` üzerinden erişebilirsiniz. Her senaryo gözlemleri matriste, sonuçların beklenen değerlerle karşılaştırmasını hesaplamalar sekmesinde gösterir.

| Deney | Gözlem |
|---|---|
| `registry` | Zamanlanmış yöntemlerin adlarını ve tetikleyici türlerini Spring’in canlı kaydından okuyun. |
| `cron` | Hafta içi görevini hafta sonuna denk gelen bir aralıkta izleyin. Berlin’de ilkbaharda atlanan ve sonbaharda iki kez yaşanan 02:30’u UTC’deki günlük çalışmalarla karşılaştırın. |
| `rate-vs-delay` | İki saniyelik aralık ve üç saniye süren çalışmalarla sabit periyot ve sabit gecikmenin sonraki zamanlarını karşılaştırın. |
| `thread-pool` | A görevini bekletip bir ve iki iş parçacıklı havuzlarda B’nin kuyruğa girip girmediğini veya başlayıp başlamadığını inceleyin. |
| `failure` | Spring istisnadan sonra görevi tekrar çalıştırır. JDK Future nesnesi istisnayla tamamlanır ve sonraki çalışmalar durur. |
| `single-runner` | İki PostgreSQL işlemi aynı danışma kilidini almaya çalışır. B, A işlemini tamamladıktan sonra kilidi alabilir. |

Spring Boot’un varsayılan zamanlayıcı havuzunda bir iş parçacığı vardır. Uzun süren bir görev diğer görevlerin başlamasını engelliyorsa önce havuz kapasitesini artırın. Her göreve `@Async` eklemek, zamanlayıcının görevi ne zaman tamamlanmış saydığını değiştirir. Bkz. [lab tanımı](../backend/src/main/resources/laboratories/labs/scheduler-control-center.json) ve [Türkçe katman](../backend/src/main/resources/laboratories/labs/i18n/scheduler-control-center.tr.json).
