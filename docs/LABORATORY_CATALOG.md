English · [Türkçe](LABORATORY_CATALOG.tr.md)

# Laboratory catalog

Product CRUD Lab is the live vertical slice. It covers Spring MVC request handling, Spring Security, DTO mapping, transactions, SQL, and Hibernate entity events. The [catalog data](../backend/src/main/resources/laboratories/catalog.json) defines navigation, module availability, and phases.

## Product CRUD Lab

| Topic | Scenarios |
| --- | --- |
| Read | Paginated listing, unsupported sort field, product details with ETag |
| Create | Successful INSERT, Bean Validation error, duplicate SKU and rollback |
| Update | PUT, PATCH with dirty checking, stale version conflict, PATCH with vs without @DynamicUpdate (Compare view) |
| Delete | Forbidden delete, create and delete a temporary product |
| Authentication | Missing token, successful JWT login, incorrect credentials |

Each lab definition includes its objectives, theory, scenario parameters and request steps, expected trace events, mentor notes, interview questions, and completion criteria. See the [live definition](../backend/src/main/resources/laboratories/labs/product-crud.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/product-crud.tr.json).

## Pass-by-Value Lab (Java Core)

The first Java Core lab (JC-01). Each request runs a real Java method on two `Box` objects and records the stack frames and heap objects before, inside and after the call. A reference is the object's real `System.identityHashCode`, so the memory view is observed, not simulated. It runs without login.

| Scenario | Kind | What the memory view shows |
| --- | --- | --- |
| `swap-does-not-swap` | BREAK | `x` and `y` are swapped inside `swap()`; the caller's `a` and `b` keep their refs |
| `mutate-vs-reassign` | HAPPY | `rename()` changes the shared object, so the caller sees it; `replace()` only repoints the copy |
| `return-the-new-values` | FIX | the method returns the references in a new order and the caller assigns them |

See the [definition](../backend/src/main/resources/laboratories/labs/pass-by-value.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/pass-by-value.tr.json).

## String Pool & Integer Cache Lab (Java Core)

JC-02 compares two values with `==` and `equals` in the server JVM. Both answers are computed while the code runs, never written in advance, and the memory view shows whether the two variables point to one object or two.

| Scenario | Kind | What the JVM answers |
| --- | --- | --- |
| `strings-compared-with-double-equals` | BREAK | two literals share one pooled object; `new String("java")` is a second object, so `==` is false |
| `intern-returns-the-pooled-string` | FIX | `intern()` returns the pooled object and `==` becomes true |
| `compile-time-vs-runtime-concat` | COMPARE | `"ja" + "va"` is folded into the literal; `prefix + "va"` builds a new String |
| `integer-cache-boundary` | BREAK | `127` comes from the Integer cache twice; `128` gives two objects with the default cache |

See the [definition](../backend/src/main/resources/laboratories/labs/string-pool-integer-cache.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/string-pool-integer-cache.tr.json).

## BigDecimal Money Lab (Java Core)

JC-03 computes money with `double` and with `BigDecimal` in the server JVM. Every value is computed while the code runs; only the expected amounts, what a person writes on paper, are fixed. The Calculations tab lists each expression with its result, its type and the expected amount, and marks the values that differ.

| Scenario | Kind | What the JVM answers |
| --- | --- | --- |
| `double-loses-cents` | BREAK | `0.1 + 0.2` is `0.30000000000000004`; ten times `0.10` is `0.9999999999999999` |
| `bigdecimal-from-a-string` | FIX | `new BigDecimal(0.1)` keeps the binary error; `new BigDecimal("0.1")` and `valueOf` hold exactly `0.1` |
| `equals-sees-the-scale` | COMPARE | `2.0` and `2.00`: `equals` is false, `compareTo` is 0, a `HashSet` keeps both |
| `divide-needs-a-rounding-mode` | FIX | `10 / 3` throws `ArithmeticException`; with scale 2 and `HALF_EVEN` it is `3.33` |
| `half-up-vs-half-even` | COMPARE | rounding `0.125 … 0.155` with `HALF_UP` totals `0.58`, with `HALF_EVEN` `0.56` |

See the [definition](../backend/src/main/resources/laboratories/labs/bigdecimal-money.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/bigdecimal-money.tr.json).

## equals & hashCode Lab (Java Core)

JC-04 defines `equals` and `hashCode` in the server JVM and runs them inside a real `HashSet`. Every value is computed while the code runs; only the expected answers are fixed. The Calculations tab lists each expression with its result, its type and the expected answer, and marks the values that differ.

| Scenario | Kind | What the JVM answers |
| --- | --- | --- |
| `no-override-two-copies` | BREAK | no override: `equals` is false and a `HashSet` keeps two copies of `Point(1, 2)` |
| `equals-without-hash-code` | BREAK | `equals` is true but the hash codes differ, so the set keeps both and `contains` is false |
| `override-both` | FIX | overriding both, or a record, gives equal hash codes, one element and a hit on `contains` |
| `mutating-a-key` | BREAK | after `p.x = 5`, `contains` and `remove` miss the object that is still in the set |
| `constant-hash-code` | COMPARE | a constant `42` is correct but puts all 1000 keys in one bucket |

See the [definition](../backend/src/main/resources/laboratories/labs/equals-hashcode.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/equals-hashcode.tr.json).

## HashMap Internals Lab (Collections)

CO-01 models `java.util.HashMap`'s put path in a small `BucketTable`: hash spreading and the bucket mask, collision chains, and the load-factor resize that splits every chain. Each put is traced as `SIMULATED`; a final `OBSERVED` note runs the same keys on a real `java.util.HashMap` in the server JVM and lists its answers in the Calculations tab.

| Scenario | Kind | What the model and the real HashMap show |
| --- | --- | --- |
| `where-a-key-lands` | COMPARE | `apple` and `cherry` land in bucket 1, `banana` and `date` in bucket 0, `elderberry` in bucket 12 |
| `collisions-build-a-chain` | BREAK | `Aa` and `BB` share hashCode `2112`; four 4-character keys share `2031744`, forming chains of 2 and 4 |
| `resize-doubles-the-table` | BREAK | the 13th Integer key crosses threshold 12: capacity 16 → 32, threshold 24, keys `16, 24, 48, 56, 80, 88` move to index + 16 |
| `presize-the-map` | FIX | `HashMap.newHashMap(13)` starts at capacity 32 and threshold 24, so 13 keys fit with no resize |

See the [definition](../backend/src/main/resources/laboratories/labs/hashmap-internals.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/hashmap-internals.tr.json).

## ArrayList Capacity Lab (Collections)

CO-02 models `java.util.ArrayList`'s capacity growth in a small `CapacityModel`: the default first allocation of 10, the 1.5× growth `oldCapacity + max(minCapacity - oldCapacity, oldCapacity >> 1)`, the explicit-zero `new ArrayList<>(0)` state, `ensureCapacity`, and `trimToSize`. Each experiment is traced as `SIMULATED` with every allocation and the taught totals; a final `OBSERVED` note replays the same script on a real `java.util.ArrayList` in the server JVM and lists its answers in the Calculations tab. The model is simulated because `elementData` is private and is not read by reflection.

| Scenario | Kind | What the model and the real ArrayList show |
| --- | --- | --- |
| `default-growth` | BREAK | 100 adds grow 0 → 10 → 15 → 22 → 33 → 49 → 73 → 109 on adds 1, 11, 16, 23, 34, 50, 74 and copy 202 elements |
| `zero-capacity` | COMPARE | `new ArrayList<>(0)` grows 1, 2, 3, 4, 6, 9, 13 and copies 25 elements, unlike the default first add of 10 |
| `give-it-a-capacity` | FIX | `new ArrayList<>(100)` and `ensureCapacity(100)` each allocate once and copy 0 elements for 100 adds |
| `trim-to-size` | COMPARE | 90 removes leave size 10 at capacity 109; `trimToSize()` shrinks to 10 and copies 10 elements |

See the [definition](../backend/src/main/resources/laboratories/labs/arraylist-capacity.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/arraylist-capacity.tr.json).

## Stream Pipeline Lab (Modern Java)

MJ-01 runs real Java Stream pipelines in the server JVM and records every call each stage lambda receives, so the trace is `OBSERVED`: stages, source elements, calls with stage and element indexes and outcome, result, total calls and untouched elements in `data.pipeline`. `find-first-vs-count` traces two pipelines in two notes; a final `OBSERVED` note checks the taught facts in the Calculations tab.

| Scenario | Kind | What the observed pipeline shows |
| --- | --- | --- |
| `lazy-no-terminal` | BREAK | `filter` and `map` with no terminal operation: 0 calls and all 8 elements untouched |
| `vertical-order` | HAPPY | `filter(even).map(*10).toList()`: filter(1), filter(2), map(2), filter(3), ... 12 calls, result `[20, 40, 60, 80]` |
| `short-circuit-limit` | COMPARE | `limit(2)` stops after 4 is mapped; 5..8 are never touched (4 untouched elements) |
| `sorted-barrier` | BREAK | `peek -> sorted() -> map(*10) -> toList()`: all 5 peek and buffered calls finish before the first map |
| `find-first-vs-count` | COMPARE | `filter(n > 3).findFirst()` makes 4 filter calls and emits 4; `count()` makes 8 filter calls and returns 5 |

See the [definition](../backend/src/main/resources/laboratories/labs/stream-pipeline.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/stream-pipeline.tr.json).

## Java 21–25 Features Lab (Modern Java)

MJ-02 shows Java 21–25 features according to the JVM that is actually running. The lab compiles for Java 21 with Java 21 syntax and APIs only, so pattern matching and sequenced collections run directly while Java 24 `Gatherers` and Java 25 `ScopedValue` are detected with `Runtime.version().feature()` and reflection: they run for real when present and report `unavailable on Java N` with the required release when absent. Every experiment traces an `OBSERVED` note with its facts in the Calculations tab.

| Scenario | Kind | What the running JVM answers |
| --- | --- | --- |
| `runtime-version` | COMPARE | `Runtime.version().feature()`, `java.vendor`, and whether `SequencedCollection` (21), `Gatherers` (24) and `ScopedValue` (25) exist |
| `pattern-matching` | HAPPY | sealed `Shape` + records classified by `switch` record deconstruction patterns and a `when` guard |
| `sequenced-collections` | COMPARE | `getFirst`, `getLast`, `reversed`, `addFirst`, `firstEntry` and `pollLastEntry` next to `get(0)`, `get(size - 1)` and iterators |
| `stream-gatherers` | HAPPY | on Java 24+: `windowFixed(3)` on 1..7 gives `[[1, 2, 3], [4, 5, 6], [7]]`; earlier: unavailable, needs Java 24 |
| `scoped-values` | HAPPY | on Java 25+: `where(key, "alice").run(...)` reads `alice` inside and `isBound` is false outside; earlier: unavailable, needs Java 25 |

See the [definition](../backend/src/main/resources/laboratories/labs/java-features.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/java-features.tr.json).


## Isolated JVM OOM & GC Lab (JVM & Memory)

JVM-01 starts a separate child JVM with `-Xmx64m -Xms16m -XX:+UseSerialGC ... -Xlog:gc:stdout` from a temporary directory holding a copy of one class file, so the leaking code never runs in the server JVM. `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS` and `_JAVA_OPTIONS` are removed from the child's environment so the production `-Xmx256m` and `-XX:+ExitOnOutOfMemoryError` do not apply; one semaphore allows a single child at a time and a second request gets `409 JVM_LAB_BUSY`. Every experiment traces two `OBSERVED` notes: the exact command line (no environment) and the parsed facts in the Calculations tab.

| Scenario | Kind | What the child JVM really did |
| --- | --- | --- |
| `heap-oom` | BREAK | retained 1 MB arrays fill the 64 MB heap to about 61 MB, then `OutOfMemoryError: Java heap space` and exit code 3 |
| `no-leak` | FIX | the same 256 MB passes through a four-array rolling window with exit code 0 and at least one GC pause |
| `gc-log` | HAPPY | unified GC log lines such as `Pause Young (Allocation Failure) 4M->0M(15M) 0.145ms` parsed into Young, Full and total pause ms |

See the [definition](../backend/src/main/resources/laboratories/labs/jvm-memory.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/jvm-memory.tr.json).


## Thread Timeline & Race Condition Lab (Concurrency)

CC-01 runs real platform threads in the server JVM against a shared counter and records every step each thread takes in `data.threads`: lanes, steps with a global `seq`, expected and actual counter, and lost updates. The `lost-update` barrier forces both reads to finish before either write, so the bad interleaving happens deterministically: both threads read 0 and both write 1, leaving 1 where 2 was expected. `synchronized-fix` and `atomic-fix` make the same two increments count with a monitor or a CAS loop; `unsynchronized-loop` runs 4 x 10 000 plain increments and reports the real, run-dependent total (at most 40 000). Every experiment traces two `OBSERVED` notes: the thread timeline in the Thread view and the facts in the Calculations tab.

| Scenario | Kind | What the thread timeline shows |
| --- | --- | --- |
| `lost-update` | BREAK | both READ 0 and WAIT at the barrier before both WRITE 1: expected 2, actual 1, lost updates 1 |
| `synchronized-fix` | FIX | LOCK, READ, WRITE, UNLOCK inside `synchronized (lock)`: expected 2, actual 2, lost updates 0 |
| `atomic-fix` | FIX | `AtomicInteger.incrementAndGet()` records CAS 1 and CAS 2: expected 2, actual 2, lost updates 0 |
| `unsynchronized-loop` | COMPARE | four lanes START and END around 10 000 plain `counter++` each: expected 40 000, actual varies per run and is at most 40 000 |

See the [definition](../backend/src/main/resources/laboratories/labs/race-condition.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/race-condition.tr.json).


## Virtual vs Platform Threads Lab (Concurrency)

CC-02 runs the same work on virtual threads and on a bounded platform-thread pool in the server JVM and measures both wall times with `System.nanoTime()`. `blocking-tasks` submits 2 000 tasks that each sleep 50 ms to `Executors.newVirtualThreadPerTaskExecutor()` and to `Executors.newFixedThreadPool(100)`: the virtual run finishes in about one sleep while the platform pool needs at least `ceil(2000 / 100) * 50 = 1000 ms`, and the lab reports both times, the speedup factor and the theoretical minimum. `carrier-threads` runs 200 virtual threads that sleep 5 ms and then report `Thread.currentThread().toString()` and `isVirtual()`, counting the distinct carrier names after `@` next to `Runtime.getRuntime().availableProcessors()`. `cpu-bound` runs `2 * availableProcessors` fixed CPU loops on both and reports the times and their ratio without an expectation: virtual threads do not make CPU work faster. `synchronized-pinning` runs `availableProcessors * 4` virtual threads sleeping 20 ms inside `synchronized` and reports the Java feature version, the wall time and whether JEP 491 is present (Java 24+). Every experiment traces one `OBSERVED` note with the facts in the Calculations tab; one semaphore allows a single experiment at a time and a second request gets `409 VIRTUAL_THREADS_LAB_BUSY`.

| Scenario | Kind | What the running JVM measured |
| --- | --- | --- |
| `blocking-tasks` | COMPARE | 2 000 × 50 ms sleeps: virtual threads about 50 ms, fixed pool of 100 platform threads at least 1000 ms, speedup factor and "virtual faster than half the platform time" exact |
| `carrier-threads` | HAPPY | 200 virtual threads, all `isVirtual()` true, on `1 <= carriers <= availableProcessors` distinct carrier platform threads |
| `cpu-bound` | BREAK | `2 * processors` CPU loops on virtual threads vs a platform pool of `processors`: about the same time, ratio informational |
| `synchronized-pinning` | COMPARE | `4 * processors` virtual threads sleeping inside `synchronized`: wall time and the JEP 491 fact from `Runtime.version().feature()` (Java 24+) |

See the [definition](../backend/src/main/resources/laboratories/labs/virtual-threads.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/virtual-threads.tr.json).


## Bean Dependency Graph Lab (Spring Core)

SC-01 reads the real running application context as a bean dependency graph and runs two isolated child contexts. `application-graph` walks the running `ConfigurableListableBeanFactory`, keeps beans under `com.javadeeplab` that are not identity, security or configuration-properties holders, sorts nodes by module and bean name, caps the graph at 120 nodes and returns the real dependency edges, including `RaceController` to `RaceService`. `bean-scopes` registers a singleton, a `@Scope("prototype")` bean, a singleton holding an injected prototype and a singleton holding `ObjectProvider` in a fresh `AnnotationConfigApplicationContext`: the singleton is the same on two lookups, the prototype is different, the injected prototype is frozen inside its holder and `ObjectProvider.getObject()` returns a new instance every time. `circular-dependency` refreshes `A(B b)` and `B(A a)` and catches `BeanCurrentlyInCreationException`, then refreshes the same cycle with `@Lazy A` injected into `B` and returns the two-bean graph with edges in both directions. Every experiment traces two `OBSERVED` notes: the graph in `data.beanGraph` and the checked facts in the Calculations tab.

| Scenario | Kind | What the real context observed |
| --- | --- | --- |
| `application-graph` | HAPPY | the live context as nodes and edges, sorted by module and bean name, with `RaceController` to `RaceService` and every included bean a singleton |
| `bean-scopes` | COMPARE | singleton same true, prototype same false, injected prototype same true (frozen), `ObjectProvider` same false |
| `circular-dependency` | BREAK | constructor cycle throws `BeanCurrentlyInCreationException`; `@Lazy` on one side starts the context with edges A to B and B to A |

See the [definition](../backend/src/main/resources/laboratories/labs/bean-graph.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/bean-graph.tr.json).


## Self-Invocation Trap Lab (Spring Core)

AOP-01 runs a proxied `GreetingService` in a fresh child context per request, with a plain config class that enables `@EnableAspectJAutoProxy` and `@EnableTransactionManagement` and a counting in-memory `AbstractPlatformTransactionManager`, and closes every context afterwards. `external-call` calls `inner()` on the bean: it is a CGLIB AOP proxy, the call passes `caller` to `proxy` to `advice` to `target.inner` and back, and the `@Around @Audited` advice runs once. `self-invocation` calls `outer()`, which calls `this.inner()`: `inner()` still executes but the advice count is 0 because the call never leaves the target. `self-injection-fix` calls `outerViaProxy()`, which gets its own proxy through an injected `ObjectProvider<GreetingService>` and calls `inner()` on it, so the advice runs once. `transactional-self-invocation` compares `outerTx()` calling `this.innerTx()` with `outerTxViaProxy()` calling `innerTx()` through the proxy: `@Transactional(REQUIRES_NEW)` begins 0 transactions and `isActualTransactionActive()` is false on the self call, and 1 transaction with active true through the proxy. Every experiment traces two `OBSERVED` notes: the call steps in `data.calls` and the checked facts in the Calculations tab.

| Scenario | Kind | What the child context observed |
| --- | --- | --- |
| `external-call` | HAPPY | bean is a CGLIB AOP proxy; a call through the proxy runs the `@Audited` advice once |
| `self-invocation` | BREAK | `this.inner()` skips the proxy and the advice (count 0) but `inner()` still executed |
| `self-injection-fix` | FIX | `ObjectProvider.getObject()` returns the self proxy, so `inner()` runs through the advice again (count 1) |
| `transactional-self-invocation` | COMPARE | `outerTx()` begins 0 transactions with active false; `outerTxViaProxy()` begins 1 with active true |

See the [definition](../backend/src/main/resources/laboratories/labs/self-invocation.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/self-invocation.tr.json).

## MapStruct Generated Code Lab (Spring Core)

MAP-01 runs the real MapStruct-generated `ProductMapperImpl` on fresh transient objects and never touches a repository or the database. `generated-implementation` inspects the `ProductMapper` bean: after unwrapping the layer-tracing proxy the generated instance is the plain `ProductMapperImpl` class that implements `ProductMapper`, is not an AOP proxy, has no `java.lang.reflect` in its packaged source under `lab-sources/` and starts each mapping method with an `if ( request == null )` check. `update-vs-patch` maps two fresh products with `description` `original` using a request whose description is null: `updateEntity` copies the null over the entity (description null) while `patchEntity` with `NullValuePropertyMappingStrategy.IGNORE` keeps `original`. `ignored-targets` shows that `@Mapping(ignore = true)` keeps `sku` at `SKU-1` after `updateEntity`, and that `toEntity` leaves `category` null and writes `DRAFT` for a null status through `defaultValue`. Every experiment traces an `OBSERVED` note on `ProductMapperImpl` with the mapper method in `methodName` and the mapping steps in `data.mapping`, and a final `OBSERVED` note with the checked facts in the Calculations tab.

| Scenario | Kind | What the generated mapper did |
| --- | --- | --- |
| `generated-implementation` | HAPPY | bean is `ProductMapperImpl`, not an AOP proxy, no `java.lang.reflect`, with an `if ( request == null )` check in the generated source |
| `update-vs-patch` | COMPARE | `updateEntity` sets description to null; `patchEntity` keeps `original` |
| `ignored-targets` | COMPARE | `sku` stays `SKU-1`; `toEntity` leaves `category` null and sets status `DRAFT` |

See the [definition](../backend/src/main/resources/laboratories/labs/mapstruct-generated.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/mapstruct-generated.tr.json).

## Custom Validation Lab (Spring Core)

VAL-01 validates demo request records with the application's real `jakarta.validation.Validator` bean and never touches a repository or the database. `custom-constraint` checks `SkuRequest(abc-1)` and `SkuRequest(ABC-1234)` against `@ValidSku`, whose `SkuValidator` receives the `SkuRule` `@Component` through Spring's `SpringConstraintValidatorFactory`: `abc-1` gives 1 violation on property `sku` with constraint `ValidSku`, `ABC-1234` gives 0, and the validator instance reports that it received the `SkuRule` bean. `field-only-dates` validates `FieldOnlyBooking` with `@NotNull` on `checkIn` 2027-01-10 and `checkOut` 2027-01-05: field constraints see only their own field, so 0 violations are reported even though check-out is before check-in. `cross-field-dates` validates `RangeCheckedBooking` with the class-level `@ValidDateRange`: `DateRangeValidator` compares the two dates, disables the default class-level violation and adds one on the `checkOut` property (`propertyPath` `checkOut`, constraint `ValidDateRange`), while a valid range gives 0 violations. Every experiment traces an `OBSERVED` note on the validator that was exercised (`SkuValidator`, Hibernate Validator's `NotNullValidator` or `DateRangeValidator`) with `methodName` `isValid` and the violations in `data.violations`, plus a final `OBSERVED` note with the checked facts in the Calculations tab.

| Scenario | Kind | What the real validator observed |
| --- | --- | --- |
| `custom-constraint` | HAPPY | `@ValidSku` rejects `abc-1` on `sku` with `ValidSku`, accepts `ABC-1234`, and the validator received the `SkuRule` bean |
| `field-only-dates` | BREAK | `@NotNull` on each date accepts a booking whose check-out is before check-in (0 violations) |
| `cross-field-dates` | FIX | class-level `@ValidDateRange` reports 1 violation on `checkOut` with `ValidDateRange`; a valid range gives 0 |

See the [definition](../backend/src/main/resources/laboratories/labs/custom-validation.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/custom-validation.tr.json).

## Jackson 3 Defaults Lab (Spring Core)

JKS-01 compares the measured Jackson 3 defaults with Jackson 2 on the real classpath and never touches a repository or the database. Each experiment runs side by side on a plain `JsonMapper.builder().build()`, the Spring Boot auto-configured `JsonMapper` bean and a plain builder with only that one feature set to its Jackson 2 default; feature states are read with `isEnabled(...)` and behaviour is shown by really serializing or deserializing a small fixed DTO. `dates` shows `DateTimeFeature.WRITE_DATES_AS_TIMESTAMPS` false for plain and Boot (ISO-8601 strings `{"date":"2026-03-15","instant":"2026-03-15T10:30:00Z"}`) and true for Jackson 2 (`{"date":[2026,3,15],"instant":1773570600.000000000}`). `property-order` shows `SORT_PROPERTIES_ALPHABETICALLY` true for plain and Boot (`apple,mango,zebra`) and false for Jackson 2 (`zebra,apple,mango`). `null-primitive` shows `FAIL_ON_NULL_FOR_PRIMITIVES` true for plain and Boot (`{"count":null}` throws `MismatchedInputException`) and false for Jackson 2 (`CountHolder[count=0]`). `trailing-tokens` shows `FAIL_ON_TRAILING_TOKENS` true for plain and Boot (`{"a":1} {"a":2}` throws `MismatchedInputException`, `{"a":1}x` throws `StreamReadException`) and false for Jackson 2 (only `SingleValue[a=1]` is read). `unknown-properties` shows `FAIL_ON_UNKNOWN_PROPERTIES` false for plain and Boot (`{"a":1,"extra":2}` gives `SingleValue[a=1]`) and true for Jackson 2 (throws `UnrecognizedPropertyException`). `exceptions` shows `JacksonException` extends `RuntimeException` and not `IOException`, and malformed JSON throws `tools.jackson.core.exc.UnexpectedEndOfInputException`. Every experiment traces an `OBSERVED` note on the mapper that was exercised with the three outcomes in `data.results`, plus a final `OBSERVED` note with the checked facts in the Calculations tab.

| Scenario | Kind | What the real mappers observed |
| --- | --- | --- |
| `dates` | COMPARE | plain and Boot write ISO-8601 strings; Jackson 2 writes numeric timestamps |
| `property-order` | COMPARE | plain and Boot sort keys alphabetically (`apple,mango,zebra`); Jackson 2 keeps declaration order (`zebra,apple,mango`) |
| `null-primitive` | COMPARE | plain and Boot throw `MismatchedInputException`; Jackson 2 produces `CountHolder[count=0]` |
| `trailing-tokens` | COMPARE | plain and Boot throw for `{"a":1} {"a":2}` and `{"a":1}x`; Jackson 2 reads `SingleValue[a=1]` |
| `unknown-properties` | COMPARE | plain and Boot ignore `extra`; Jackson 2 throws `UnrecognizedPropertyException` |
| `exceptions` | COMPARE | `JacksonException` extends `RuntimeException`; malformed JSON throws `UnexpectedEndOfInputException` |

See the [definition](../backend/src/main/resources/laboratories/labs/jackson3.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/jackson3.tr.json).

## Entity Lifecycle Lab (Database)

JPA-01 runs four experiments against the real `EntityManager` on PostgreSQL inside a `TransactionTemplate` that calls `status.setRollbackOnly()` at the end, so no `lab_jpa_note` row is left behind and no repository or `save()` call is used. `persist-flush` creates `LabNote("original")`: `contains` is false before `persist`, true after `persist`, and the id is assigned after `flush`. `detach-merge` persists and flushes, detaches the instance, sets the title to `changed` on the detached object, flushes and finds the row again: the title is still `original` (the BREAK, because a detached change is never flushed); `merge(detached)` then returns a different managed instance (`contains(returned)` true, `contains(detached)` false) and after flush, clear and find the title is `changed` (the FIX). `dirty-checking` reads version 0 after persist and flush, calls `setTitle("changed")` on the managed entity and flushes again: dirty checking runs the UPDATE and version becomes 1 with no `save()` call. `remove` takes the entity out of the persistence context (`contains` false) and after flush `find` by id returns null. Every lifecycle step records an `OBSERVED` note on `EntityLifecycleLabServiceImpl` with `data.lifecycle` holding the cumulative `steps` (`seq`, `operation`, `state`, `contains`, `id`, `note`) and `current`, plus a final `OBSERVED` note with the checked facts in the Calculations tab.

| Scenario | Kind | What the real EntityManager observed |
| --- | --- | --- |
| `persist-flush` | HAPPY | transient before `persist` (`contains` false), managed after (`contains` true), id assigned after `flush` |
| `detach-merge` | BREAK | a change on a detached entity is lost on flush (title stays `original`); `merge` returns a different managed instance and the title becomes `changed` |
| `dirty-checking` | HAPPY | version 0 after persist and flush; a managed `setTitle` flushes an UPDATE and version 1 with no `save()` |
| `remove` | HAPPY | `contains` false after `remove`; after flush `find` returns null |

See the [definition](../backend/src/main/resources/laboratories/labs/entity-lifecycle.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/entity-lifecycle.tr.json).

## N+1 Query Lab (Database)

JPA-02 loads the 100 seeded `lab_n1_order` rows with their 200 `lab_n1_order_line` rows inside a read-only `TransactionTemplate` and counts the SQL statements that really reached the PostgreSQL driver. The count comes from the Learning Trace Engine: `JdbcTraceListener` records one `SQL` event through datasource-proxy for every statement, `TraceRecorder` increments the request's SQL counter, and `TraceSqlCounter` diffs that counter before and after the experiment, so nothing is hard-coded and the seeded rows never change. `naive-loop` runs `SELECT o FROM LabOrder o ORDER BY o.id` and touches each lazy `lines` collection in a loop: 101 statements (1 + 100, the BREAK). `join-fetch` uses `SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines ORDER BY o.id`: 1 statement. `entity-graph` calls a Spring Data repository method with `@EntityGraph(attributePaths = "lines")`: 1 statement. `batch-size` calls `Session.setFetchBatchSize(25)` for its own transaction only and keeps the lazy mapping and global settings unchanged: 1 + ceil(100 / 25) = 5 statements. `dto-projection` runs the constructor-expression query `SELECT new ...OrderLineCount(o.id, count(l)) ... GROUP BY o.id ORDER BY o.id`: 1 statement, 100 rows and 200 lines counted with no entity loaded. Every experiment records one `OBSERVED` note on `NPlusOneLabServiceImpl` with `data.queries` (`strategy`, `statements`, `sample` of the first up to three SQL strings truncated to 300 characters), plus a final `OBSERVED` note with the checked facts (`SQL statements`, `orders loaded` 100, `order lines loaded` 200) in the Calculations tab.

| Scenario | Kind | What the real trace recorded |
| --- | --- | --- |
| `naive-loop` | BREAK | a lazy collection in a loop: 1 + 100 = 101 SELECT statements for 100 orders and 200 lines |
| `join-fetch` | FIX | `LEFT JOIN FETCH o.lines` with `DISTINCT`: 1 statement for 100 orders and 200 lines |
| `entity-graph` | FIX | `@EntityGraph(attributePaths = "lines")` repository method: 1 statement |
| `batch-size` | FIX | `Session.setFetchBatchSize(25)`: 1 order query + 4 `IN` batches = 5 statements |
| `dto-projection` | FIX | `OrderLineCount` constructor expression with `GROUP BY`: 1 statement, 100 rows, 200 lines, no entities |

See the [definition](../backend/src/main/resources/laboratories/labs/n-plus-one.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/n-plus-one.tr.json).

## Dynamic Query Builder Lab (Database)

SPEC-01 seeds 60 `lab_spec_product` rows (Flyway `V7`, no index other than the primary key) with a deterministic category, price, stock and name, including an `internal_cost` column that is deliberately not filterable. A sealed `FilterNode` tree (AND / OR / NOT / comparisons with EQ, GT, GTE, LT, LTE and LIKE) is checked against `FieldAllowlist` and turned recursively into a Spring Data JPA `Specification` by `SpecificationBuilder`; `FilterRenderer` prints the tree for the trace and `NativeSqlRenderer` renders the same tree to parameterized native SQL with bound values. Every experiment runs in a read-only `TransactionTemplate`. `and-filter` runs `AND(category = BOOKS, price >= 30.00)`: 1 SQL statement and 13 matching rows. `or-tree` runs the nested `AND(OR(category = BOOKS, price < 15.00), NOT(name LIKE %Java%))`: 1 statement and 22 rows. `rejected-field` names `internalCost`: the allowlist rejects it with `RejectedFieldException` before any Specification or SQL is built, so 0 SQL statements run. `page-vs-slice` runs the same filter with page size 5: `Page` runs 2 statements (select + count), `Slice` runs 1 statement (select with size + 1 rows). `explain` renders the filter to `(category = ? AND price >= ?)`, runs a native count (13 rows) and `EXPLAIN (FORMAT JSON)` with bound parameters, reporting a `Seq Scan` on `lab_spec_product` in 2 statements. Expected match counts are computed in Java from the seed formula for ids 1 to 60, never by running the Specification again.

| Scenario | Kind | What the real trace recorded |
| --- | --- | --- |
| `and-filter` | HAPPY | `AND(category = BOOKS, price >= 30.00)` Specification: 1 statement, 13 matching rows |
| `or-tree` | HAPPY | nested `AND(OR(...), NOT(... LIKE ...))` Specification: 1 statement, 22 matching rows |
| `rejected-field` | FIX | `internalCost` rejected by `FieldAllowlist` before any SQL: 0 statements, 0 rows |
| `page-vs-slice` | COMPARE | `Page`: 2 statements (select + count); `Slice`: 1 statement (size + 1 rows); 13 matches |
| `explain` | HAPPY | parameterized native SQL: `Seq Scan` on `lab_spec_product` and 13 matching rows in 2 statements |

See the [definition](../backend/src/main/resources/laboratories/labs/specifications.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/specifications.tr.json).


## Transaction Propagation Lab (Database)

TX-01 runs Spring's seven `@Transactional` propagation types through real Spring proxies on PostgreSQL. Each experiment opens a fresh child context (closed in try-with-resources) with a `DataSourceTransactionManager` on the application `DataSource`, with `nestedTransactionAllowed` enabled so `NESTED` uses JDBC savepoints, and two proxied beans: `OuterTxBean` (`REQUIRED` methods that write a row labeled `outer` and call the inner bean through its proxy) and `InnerTxBean` (one method per propagation type, each writing a row labeled `inner` and recording `TransactionSynchronizationManager.isActualTransactionActive()`, `TransactionStatus.isNewTransaction()` and `joinedOuter = active && !newTransaction`). Rows go to the lab-only `lab_tx_event` table (Flyway `V8`, indexed on `run_id`) under a fresh UUID run id. After the proxied calls finish the service reads the surviving labels, always deletes the run id rows in a `finally` block and checks the observed transaction state and rollback outcome against Spring's documented semantics. Every experiment records one `OBSERVED` note on `TransactionPropagationLabServiceImpl` with `data.propagation` plus the checked facts in the Calculations tab.

| Scenario | Kind | What the real transaction observed |
| --- | --- | --- |
| `required` | COMPARE | inner joins the outer `REQUIRED` transaction; the outer rollback discards both rows: 0 rows |
| `supports` | HAPPY | no outer transaction: `SUPPORTS` starts none (`isActualTransactionActive()` false), the insert auto-commits: 1 row (`inner`) |
| `mandatory` | COMPARE | no outer transaction: `IllegalTransactionStateException` before the body runs: 0 rows |
| `requires-new` | FIX | `REQUIRES_NEW` suspends the outer transaction, commits its own row; the outer rollback keeps it: 1 row (`inner`) |
| `not-supported` | COMPARE | `NOT_SUPPORTED` suspends the outer transaction and auto-commits the inner insert; the outer rollback keeps it: 1 row (`inner`) |
| `never` | COMPARE | `NEVER` inside an active transaction throws `IllegalTransactionStateException`; the outer transaction rolls back: 0 rows |
| `nested` | FIX | `NESTED` runs on a JDBC savepoint; the inner exception rolls back only the inner row and the outer commits: 1 row (`outer`) |

See the [definition](../backend/src/main/resources/laboratories/labs/transaction-propagation.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/transaction-propagation.tr.json).

## Transaction Isolation Lab (Database)

TX-02 runs nine isolation experiments on PostgreSQL 18 MVCC with two JDBC connections, `A` and `B`, opened from the application `DataSource` and interleaved in a fixed order on one thread (no threads, no latches): both connections use `autoCommit(false)` and the experiment's isolation level, `A` commits or rolls back before `B` touches any row `A` changed so `B` never waits for a row lock, and in a `finally` block both connections are rolled back, restored to their original isolation level and auto-commit mode and closed (try-with-resources) while the run id rows are deleted. Rows live in the new lab-only `lab_iso_account` table (Flyway `V9`, indexed on `run_id`, columns `id`, `run_id`, `owner`, `balance`, `on_call`), seeded with separate auto-commit statements under a fresh UUID run id. Each experiment records one `OBSERVED` note per step (`A reads 100`, `B commits`, ...) with `data.isolationStep`, plus a final `OBSERVED` note with `data.calculations` checked against PostgreSQL's documented isolation semantics; SQLSTATE is read from `SQLException.getSQLState()` walking the cause chain and reported as `none` when nothing failed.

| Scenario | Kind | What PostgreSQL MVCC observed |
| --- | --- | --- |
| `dirty-read` | COMPARE | `A` at READ UNCOMMITTED, `B` updates 100 to 500 without committing: `A` still reads 100, no dirty read, `SQLSTATE none` |
| `non-repeatable-read-committed` | BREAK | READ COMMITTED: `A` reads 100, `B` commits 200, second read 200: anomaly observed |
| `non-repeatable-read-repeatable` | FIX | REPEATABLE READ: `A` reads 100 twice: anomaly prevented |
| `phantom-read-committed` | BREAK | READ COMMITTED: `A` counts 2 rows above 50, `B` inserts and commits a third, second count 3: phantom |
| `phantom-read-repeatable` | FIX | REPEATABLE READ: second count stays 2: phantom prevented |
| `lost-update-committed` | BREAK | READ COMMITTED: both read 100, `A` commits 110, `B` writes 120: final 120, `A`'s +10 lost |
| `lost-update-repeatable` | FIX | REPEATABLE READ: `B`'s UPDATE fails with SQLSTATE 40001, rolls back: final 110 |
| `write-skew-repeatable` | BREAK | REPEATABLE READ: both doctors count 2, each sets itself off call, both commit: final on-call count 0 |
| `write-skew-serializable` | FIX | SERIALIZABLE: `B` fails with SQLSTATE 40001 on UPDATE or COMMIT: final on-call count 1 |

See the [definition](../backend/src/main/resources/laboratories/labs/transaction-isolation.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/transaction-isolation.tr.json).

## Transaction Rollback Rules Lab (Database)

TX-03 runs eight rollback-rule experiments through real Spring `@Transactional` proxies on PostgreSQL. Each experiment opens a fresh child context (closed in try-with-resources) with a `DataSourceTransactionManager` on the application `DataSource` and proxied demo beans: `RollbackTxBean` for the single-method experiments and `RollbackOuterBean` plus `RollbackInnerBean` for `unexpected-rollback`, where the inner bean is injected so the call crosses its proxy. Rows go to the existing lab-only `lab_tx_event` table (Flyway `V8`, indexed on `run_id`) under a fresh UUID run id: single-method experiments write one row labeled with the experiment slug, and `unexpected-rollback` writes rows labeled `outer` and `inner`. A `TransactionSynchronization` registered on the active transaction records `afterCompletion(int status)` and reports `transaction rolled back` true only for `STATUS_ROLLED_BACK`. After the proxied calls finish the service reads the surviving labels, always deletes the run id rows in a `finally` block and checks the observed outcome against Spring's documented rollback rules. Every experiment records one `OBSERVED` note on `TransactionRollbackLabServiceImpl` with `data.rollback` plus the checked facts in the Calculations tab.

| Scenario | Kind | What the real transaction observed |
| --- | --- | --- |
| `runtime-exception` | HAPPY | `IllegalStateException` leaves the proxy: the default rule rolls back, 0 rows |
| `checked-exception` | BREAK | checked `LabCheckedException` leaves the proxy: the default rule COMMITS, 1 row (`checked-exception`) |
| `rollback-for` | FIX | `rollbackFor = LabCheckedException.class` makes the checked exception roll back: 0 rows |
| `no-rollback-for` | COMPARE | `noRollbackFor = IllegalArgumentException.class` makes the runtime exception commit: 1 row (`no-rollback-for`) |
| `caught-inside` | BREAK | `IllegalStateException` is caught inside the method and nothing reaches the proxy: commits, 1 row (`caught-inside`) |
| `unexpected-rollback` | BREAK | inner REQUIRED call marks the shared transaction rollback-only; the catching outer commit throws `UnexpectedRollbackException`: 0 rows |
| `error` | HAPPY | `AssertionError` leaves the proxy: the default rule includes `Error`, so it rolls back, 0 rows |
| `set-rollback-only` | FIX | `setRollbackOnly()` on the current status rolls back on commit with no exception: 0 rows |

See the [definition](../backend/src/main/resources/laboratories/labs/transaction-rollback.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/transaction-rollback.tr.json).

## Optimistic Locking Lab (Database)

LK-01 runs four optimistic locking experiments on PostgreSQL with two users, `A` and `B`, who both read `stock` 10 and `version` 0 before either writes. Rows live in the new lab-only `lab_lk_stock` table (Flyway `V10`, indexed on `run_id`, columns `id`, `run_id`, `product`, `stock`, `version`), seeded once per run with a fresh UUID run id. Each user reads in its own short read-only `TransactionTemplate` on the application's JPA `TransactionManager` and keeps the detached entity; `A` then writes `stock - 3` in its own transaction and commits, and `B` writes its stale copy `stock - 4` in its own transaction. Each write transaction calls Hibernate `StatelessSession.update` on the transaction's JDBC connection, so Hibernate directly issues the versioned `UPDATE ... WHERE id = ? AND version = ?` and its 0 affected rows raise the stale-state failure (Hibernate 7's `EntityManager.merge` would compare a changed detached version with the loaded row and fail before any SQL). Two entities share the table: `LabUnversionedStock` maps `version` read-only with no `@Version`, while `LabVersionedStock` maps it with `@Version`. After all writes the service reads the final row with a fresh query, always deletes the run id rows in a `finally` block and checks the observed facts against the hard-coded expected values. Each step records an `OBSERVED` note on `OptimisticLockingLabServiceImpl` with `data.lockingStep` (the failed `version-sql` step also carries `data.sql`, `data.versionPredicate` and `data.rowsUpdated`) plus a final checked note with `data.calculations`.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `without-version` | BREAK | no `@Version`: B's UPDATE matches by id and overwrites A: final stock 6, version 0, no exception, lost update true |
| `with-version` | FIX | `@Version`: A commits stock 7 version 1; B's stale `WHERE id = ? AND version = ?` affects 0 rows and fails with `OptimisticLockException`: final stock 7, version 1 |
| `retry` | FIX | after the failure B re-reads stock 7 version 1, applies `7 - 4 = 3` and commits: final stock 3, version 2, B attempts 2 |
| `version-sql` | COMPARE | B's failed UPDATE contains `version=?` after normalizing whitespace and case, affects 0 rows: final stock 7, version 1 |

See the [definition](../backend/src/main/resources/laboratories/labs/optimistic-locking.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/optimistic-locking.tr.json).

## Pessimistic Locking Lab (Database)

LK-02 runs five pessimistic locking experiments on PostgreSQL with a raw JDBC lock holder `A` and a JPA contender `B` on one thread. Rows live in the new lab-only `lab_lk_job` table (Flyway `V11`, indexed on `run_id`, columns `id`, `run_id`, `name`, `status`), and every experiment seeds five rows (`job-1` to `job-5`, status `NEW`) under a fresh UUID run id. `A` opens a connection from the application `DataSource` with `autoCommit(false)` and locks rows with plain parameterized `SELECT id FROM lab_lk_job WHERE id = ? FOR UPDATE` or `FOR SHARE`, keeping the transaction open while `B` tries; a `finally` block rolls back, restores auto-commit and closes it. `B` uses the application JPA `TransactionManager` inside `TransactionTemplate`s: `EntityManager.find` with `LockModeType.PESSIMISTIC_WRITE` or `PESSIMISTIC_READ`, or a JPQL query with `PESSIMISTIC_WRITE`, plus the hint `jakarta.persistence.lock.timeout` (Hibernate 7.4 reads it into `LockOptions`; its PostgreSQL dialect renders `PESSIMISTIC_WRITE` as `FOR NO KEY UPDATE OF <alias>`, an exclusive row lock that conflicts with A's `FOR UPDATE` and `FOR SHARE`, and `PESSIMISTIC_READ` as `FOR SHARE OF <alias>`, then appends `nowait` for `0` and `skip locked` for `-2`). `lock-timeout` runs `SET LOCAL lock_timeout = '200ms'` on `B`'s transaction connection and a plain `FOR UPDATE` on `job-1`, so `B` waits at least 150 ms and fails with SQLSTATE `55P03`; `nowait` adds `nowait` to B's `FOR NO KEY UPDATE` and fails immediately with `55P03`; `skip-locked` holds `job-1` and `job-2` and `B`'s query with limit 3 returns `job-3`, `job-4` and `job-5`; `shared-read` holds `FOR SHARE` so `B`'s `FOR SHARE OF <alias> NOWAIT` succeeds while its separate `FOR NO KEY UPDATE OF <alias> NOWAIT` fails with `55P03`; `after-commit` commits `A` so `B`'s `FOR NO KEY UPDATE OF <alias> NOWAIT` succeeds. Hibernate's `55P03` failure surfaces as `jakarta.persistence.PessimisticLockException` because `PostgreSQLDialect.causesRollback` marks it for rollback. The SQL Hibernate generated for `B` is sampled from the trace SQL events through `pessimisticLockingSqlCapture`, and every experiment records an `OBSERVED` note per step with `data.pessimisticStep`, a cleanup note and a final checked note with `data.calculations`.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `lock-timeout` | COMPARE | `A` holds `job-1 FOR UPDATE`; `B` waits with `SET LOCAL lock_timeout = '200ms'` and fails with `PessimisticLockException`, SQLSTATE `55P03`, waited >= 150 ms true, jobs B got none |
| `nowait` | FIX | `B` generates `FOR NO KEY UPDATE ... NOWAIT` and fails immediately with `55P03` and `PessimisticLockException`; jobs B got none |
| `skip-locked` | FIX | `A` locks `job-1` and `job-2`; `B` generates `FOR NO KEY UPDATE ... SKIP LOCKED` with limit 3 and gets `job-3`, `job-4` and `job-5` with no exception |
| `shared-read` | COMPARE | `A` holds `job-1 FOR SHARE`; `B`'s `FOR SHARE ... NOWAIT` gets `job-1`, its separate `FOR NO KEY UPDATE ... NOWAIT` fails with `55P03` |
| `after-commit` | HAPPY | `A` commits and releases the lock; `B`'s `FOR NO KEY UPDATE ... NOWAIT` succeeds and gets `job-1` with SQLSTATE none |

See the [definition](../backend/src/main/resources/laboratories/labs/pessimistic-locking.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/pessimistic-locking.tr.json).

## Locking Strategies Lab (Database)

LK-03 runs the same lost-update race on PostgreSQL under eight locking strategies and compares them. Rows reuse the existing lab-only `lab_lk_stock` table from `V10` (no new migration); every experiment seeds one row (product `widget`, stock 10, version 0) under a fresh UUID run id and opens two JDBC connections `A` and `B` from the application `DataSource` with `autoCommit(false)` and the strategy isolation level, stepping them in a fixed order on one thread. Nothing waits for a lock: conflicts surface immediately through `SELECT ... FOR UPDATE NOWAIT` (SQLSTATE `55P03`), `pg_try_advisory_xact_lock` (returns false) or a serialization failure (`40001`). `no-lock` ends at stock 6 (lost update true), `atomic-update` runs `UPDATE lab_lk_stock SET stock = stock - ? WHERE run_id = ? AND stock >= ?` for both transactions and ends at 3, `optimistic-version` rejects B's stale versioned UPDATE (0 rows) at 7, `optimistic-retry` re-reads stock 7 version 1 and retries to commit 3 after 1 retry, `pessimistic-nowait` makes B fail with `55P03` while A holds `FOR UPDATE` and ends at 7, `repeatable-read` and `serializable` abort B's UPDATE with `40001` and end at 7, and `advisory-lock` derives a key from the run id so B's try returns false and ends at 7. `compare` calls the same per-strategy path for all eight strategies and returns `<slug> final stock` and `<slug> B outcome` for each. The SQL each step ran is captured from the trace SQL events through `lockingStrategiesSqlCapture`; every step records an `OBSERVED` note with `data.lockingStrategiesStep`, followed by a cleanup note and a final checked note with `data.calculations` (final stock, B outcome, B SQLSTATE, lost update, B retries, rows updated by B, rows left after cleanup 0). Both connections are always rolled back, restored and closed, and the run id rows are deleted in a `finally` block.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `no-lock` | BREAK | both read 10; A commits 7, B overwrites with 6: final stock 6, B committed, SQLSTATE none, lost update true |
| `atomic-update` | FIX | guarded `UPDATE stock = stock - ?` by A then B: final stock 3, B committed, rows updated by B 1, lost update false |
| `optimistic-version` | FIX | A commits stock 7 version 1; B's stale `WHERE version = 0` updates 0 rows: final stock 7, B rejected |
| `optimistic-retry` | FIX | B re-reads stock 7 version 1 and retries with version 1: final stock 3, B committed, B retries 1 |
| `pessimistic-nowait` | FIX | A holds `SELECT ... FOR UPDATE`; B's `FOR UPDATE NOWAIT` fails with SQLSTATE `55P03`: final stock 7, B rejected |
| `repeatable-read` | COMPARE | both read 10 at REPEATABLE READ; B's UPDATE after A commits fails with SQLSTATE `40001`: final stock 7, B rejected |
| `serializable` | COMPARE | both read 10 at SERIALIZABLE; B's UPDATE after A commits fails with SQLSTATE `40001`: final stock 7, B rejected |
| `advisory-lock` | FIX | A's `pg_try_advisory_xact_lock` returns true, B's returns false and B writes nothing: final stock 7, B rejected, SQLSTATE none |
| `compare` | COMPARE | all eight strategies sequentially: 16 rows (`<slug> final stock`, `<slug> B outcome`), all exact, rows left after cleanup 0 |

See the [definition](../backend/src/main/resources/laboratories/labs/locking-strategies.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/locking-strategies.tr.json).

## Deadlock Lab (Database)

DB-01 produces a real PostgreSQL deadlock and inspects lock waits with `pg_locks` and `pg_blocking_pids`. Rows live in the new lab-only `lab_dl_account` table (Flyway `V12`, indexed on `run_id`, columns `id`, `run_id`, `name`, `balance`); every experiment seeds two rows (`account-1` and `account-2`, balance 100 each) under a fresh UUID run id. The runner opens three connections from the application `DataSource`: `A` and `B` with `autoCommit(false)` and `SET LOCAL statement_timeout = '5s'` plus `SET LOCAL lock_timeout = '4s'` as safety nets, and an auto-commit observer. Each backend pid is read with `SELECT pg_backend_pid()`. The blocking `UPDATE lab_dl_account SET balance = balance - 10 WHERE id = ?` statements run on a two-thread `ExecutorService` that is always shut down with `shutdownNow` and `awaitTermination` in a `finally` block, while the request thread polls `SELECT count(*) FROM pg_locks WHERE pid = ? AND NOT granted` from the observer every 20 ms for up to 3 s until a session really waits and joins the futures with an 8 s timeout; `deadlock_timeout` is left at its 1 s default. Connections are always closed (try-with-resources) and failed transactions rolled back. `deadlock` makes A lock `account-1` and B lock `account-2`, then A blocks on `account-2` on worker 1 and B blocks on `account-1` on worker 2; PostgreSQL aborts exactly one side with SQLSTATE `40P01`, the victim rolls back and the survivor commits both of its updates (final balance sum 180, victim reported as `A or B`). `consistent-order` makes both lock `account-1` then `account-2`, so B waits for A and both commit (0 deadlocks, final balance sum 160). `blocking-view` holds `account-1` on A while B waits, snapshots the not-granted `pg_locks` rows of B (`locktype transactionid`, mode `ShareLock`) and `pg_blocking_pids(B)` containing the pid of A, then rolls both back (final balance sum 200). The SQL each step ran is captured from the trace SQL events through `deadlockSqlCapture`; worker threads borrow the request trace context only so datasource-proxy records their SQL, and the `OBSERVED` notes are recorded on the request thread after the runner returned: one note per step with `data.deadlockStep`, pids, `pg_locks` rows and blocking pids, followed by a cleanup note and a final checked note with `data.calculations` (rows left after cleanup 0).

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `deadlock` | BREAK | A locks `account-1`, B locks `account-2`, each blocks on the other row; PostgreSQL aborts exactly one with SQLSTATE `40P01`: 1 deadlock, 1 committed, 1 rolled back, final balance sum 180 |
| `consistent-order` | FIX | both lock `account-1` then `account-2`; B waits for A, A commits, B commits: 0 deadlocks, 2 committed, final balance sum 160 |
| `blocking-view` | COMPARE | A holds `account-1`; B waits with locktype `transactionid`, mode `ShareLock`; `pg_blocking_pids(B)` contains the pid of A; both roll back, final balance sum 200 |

See the [definition](../backend/src/main/resources/laboratories/labs/deadlock.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/deadlock.tr.json).

## Execution Plan Lab (Database)

SQL-01 shows PostgreSQL's real execution plan of the same query on the seeded `lab_plan_order` table (Flyway `V13`, 20 000 deterministic rows, columns `id`, `order_no`, `customer_id`, `status`, `email`, `amount`, no index besides the primary key and no unique constraint) before and after an index, with `EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)` and bound parameters. Every experiment gets a fresh UUID request id and a unique index name `lab_plan_idx_<8 hex chars>` and runs on one connection from the application `DataSource` with `autoCommit(false)` and `SET LOCAL statement_timeout = '5s'`; the `finally` block always rolls the transaction back, so no index survives, and the service then counts the `lab_plan_idx_%` indexes in `pg_indexes` on `lab_plan_order` (0). `no-index`: `order_no = ?` with `ORD-012345` is a `Seq Scan` returning 1 row. `with-index`: the same query before and after `CREATE INDEX ... ON lab_plan_order (order_no)` is a `Seq Scan` then an `Index Scan` using the created index, 1 row, lower root `Total Cost` (cost before and after reported informationally). `low-selectivity`: an index on `status` is created where `status = 'NEW'` matches 19 000 of the 20 000 rows (about 95 percent, since the seed leaves 1 000 `PAID` rows on every 20th id); the planner ignores the created index and keeps the `Seq Scan` returning 19 000 rows, while `SET LOCAL enable_seqscan = off` inside the same rolled-back transaction shows a forced index plan with a higher total cost (`index plan would cost more` true, both costs informational). `function-on-column`: an index on `email` is not used by `lower(email) = ?` with `user12345@example.test` (`Seq Scan`, 1 row). `expression-index`: an index on `lower(email)` is used by the same query (any node names the created index, so `index used` is exact while the `Index Scan` or `Bitmap Heap Scan` node type is informational), 1 row, lower root `Total Cost`. The SQL each step ran is captured from the trace SQL events through `planSqlCapture`; each step is an `OBSERVED` note whose data holds the plan as indented readable text lines and the execution time in ms only in data, followed by a rollback note and a final checked note with `data.calculations`.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `no-index` | BREAK | no index besides the primary key: `Seq Scan`, 1 row, index used false |
| `with-index` | FIX | `CREATE INDEX ... (order_no)`: `Index Scan` using the created index, 1 row, lower total cost |
| `low-selectivity` | COMPARE | index on `status` is ignored for `status = 'NEW'` (19 000 of 20 000 rows match): `Seq Scan`, 19 000 rows, index used false; the forced index plan costs more |
| `function-on-column` | COMPARE | index on `email` is not used by `lower(email) = ?`: `Seq Scan`, 1 row, index used false |
| `expression-index` | FIX | `CREATE INDEX ... (lower(email))`: created index used, 1 row, lower total cost |

See the [definition](../backend/src/main/resources/laboratories/labs/execution-plan.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/execution-plan.tr.json).

## Open-in-View Lab (Database)

NEW-02 shows what `spring.jpa.open-in-view` (OSIV) changes when a lazy association is touched in the view after the service transaction has ended. The application keeps `open-in-view: false`, and every experiment reuses the read-only JPA-02 tables `lab_n1_order` (100 orders) and `lab_n1_order_line` (2 lines per order) with no new migration. The service phase is the separate `OpenInViewOrderReader` bean whose `@Transactional(readOnly = true)` methods run through the Spring proxy, so their transaction ends when they return. The "on" cases wrap the experiment in Spring's real `OpenEntityManagerInViewInterceptor` called programmatically: `setEntityManagerFactory`, `preHandle(webRequest)` on a `ServletWebRequest` built from the current request in `RequestContextHolder`, and `afterCompletion(webRequest, null)` in a `finally` block, so no EntityManagerHolder stays bound. The view phase is plain code outside any transaction that records `TransactionSynchronizationManager.isActualTransactionActive()` (always false) and touches `order.getLines().size()` and each line's product. The mapping is a LAZY `@OneToMany` with no `@BatchSize`, no `@Fetch(SUBSELECT)` and no `hibernate.default_batch_fetch_size`, so batch fetching does not apply. SQL is counted separately for the service and view phases from the trace SQL events through `openInViewSqlCounter`. `osiv-off`: the reader loads order 1 (1 SELECT) and the view throws `LazyInitializationException` with 0 view SQL and 0 lines read. `osiv-on`: the interceptor keeps the EntityManager open and the view runs 1 hidden SELECT for 2 lines. `osiv-on-list`: the reader loads orders 1..10 in one query and the view runs 10 hidden SELECTs (one per order) for 20 lines. `fetch-join`: OSIV off, the reader runs `SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines WHERE o.id BETWEEN :from AND :to ORDER BY o.id` (1 SELECT, 10 orders, 20 lines) and the view reads all 20 lines with 0 SQL. Each experiment records OBSERVED notes for the service and view phases and a final checked note with `data.calculations`; "EntityManager left bound" is false everywhere.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `osiv-off` | BREAK | OSIV off: `LazyInitializationException` in the view, service SQL 1, view SQL 0, lines read 0 |
| `osiv-on` | COMPARE | OSIV on: the view runs 1 hidden SELECT for 2 lines, transaction active in view false |
| `osiv-on-list` | COMPARE | OSIV on with 10 orders: the view runs 10 hidden SELECTs for 20 lines |
| `fetch-join` | FIX | OSIV off with `LEFT JOIN FETCH` + `DISTINCT`: 10 orders and 20 lines in 1 service SQL, view SQL 0 |

See the [definition](../backend/src/main/resources/laboratories/labs/open-in-view.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/open-in-view.tr.json).

## ddl-auto Lab (Database)

NEW-03 shows what happens when Hibernate `spring.jpa.hibernate.ddl-auto=update` and Flyway both manage the same schema on PostgreSQL. The application keeps `spring.jpa.hibernate.ddl-auto: validate` with Flyway enabled, and Flyway V14 adds the lab-only read-only table `lab_ddl_customer` (`id BIGINT PRIMARY KEY`, `name VARCHAR(40) NOT NULL`, seeded with Ada and Linus). The lab mappings are plain POJOs with no `@Entity` (one class per mapping shape) mapped only by `labs-ddl/*.orm.xml` resources (never `META-INF/orm.xml`), loaded into a separate Hibernate 7.4 `StandardServiceRegistry` built on the application `DataSource` with the PostgreSQL dialect and `hibernate.hbm2ddl.auto=none` and destroyed in a `finally` block; the main persistence unit metamodel never contains the POJO. Update DDL is generated through `SchemaManagementTool` and `SchemaMigrator` with a `SCRIPT`-only `TargetDescriptor` writing into memory, so Hibernate never executes DDL; `flyway-conflict` is the only experiment that applies DDL, on one JDBC connection with `autoCommit(false)`, `SET LOCAL statement_timeout = '5s'` and `SET LOCAL lock_timeout = '2s'`, always rolling back in `finally`. Every request re-reads `information_schema.columns` and checks that `lab_ddl_customer` has exactly `id` and `name`.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `update-script` | COMPARE | Mapping v2 adds `nickname varchar(60)`: 1 generated statement, nothing dropped or altered, schema unchanged |
| `rename-trap` | BREAK | Mapping v3 adds `full_name ... not null` and never drops `name`; schema unchanged |
| `flyway-conflict` | BREAK | Update DDL applied in a rolled-back transaction, duplicate Flyway ALTER fails with SQLSTATE `42701`, history rows mentioning nickname 0 |
| `validate` | FIX | `SchemaManagementException` mentions nickname; validate ignores the 40 to 100 length change while update emits an ALTER |

See the [definition](../backend/src/main/resources/laboratories/labs/ddl-auto.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/ddl-auto.tr.json).

## Foreign Key Index Lab (Database)

NEW-04 shows that PostgreSQL does not index the child side of a foreign key. Flyway `V15` adds the lab-only tables `lab_fk_parent` (1 000 rows, ids 1..1000) and `lab_fk_child` (50 000 rows, `parent_id = ((i - 1) % 500) + 1`, constraint `lab_fk_child_parent_fk`, primary key on `id` only, no index on `parent_id`, both tables analyzed), so only parents 1..500 have children and parents 501..1000 have none. Every experiment runs on JDBC connections from the application `DataSource` with `autoCommit(false)`, `SET LOCAL statement_timeout = '5s'` and `SET LOCAL lock_timeout = '2s'`, reads `SELECT seq_scan, COALESCE(idx_scan, 0) FROM pg_stat_xact_user_tables WHERE relname = 'lab_fk_child'` before and after the `DELETE` and treats a missing row or null counter as 0; the `finally` block always rolls every transaction back and restores `autoCommit`. `no-index`: `DELETE FROM lab_fk_parent WHERE id = ?` with 501 gives child `seq_scan` delta 1, `idx_scan` delta 0 and deleted rows 1. `with-index`: `CREATE INDEX lab_fk_idx_<8 hex chars> ON lab_fk_child(parent_id)` inside the same transaction, then the same delete gives `seq_scan` delta 0, `idx_scan` delta 1 and deleted rows 1. `batch-delete`: two separate rolled-back transactions delete parents 501..520 with `DELETE FROM lab_fk_parent WHERE id BETWEEN ? AND ?`; without an index the per-row RI trigger gives `seq_scan` delta 20, `idx_scan` delta 0 and deleted rows 20, and with the index created in the second transaction `seq_scan` delta 0, `idx_scan` delta 20 and deleted rows 20. `find-missing`: a read-only catalog query over `pg_constraint` (`contype = 'f'`) and `pg_index` returns foreign keys on `lab_fk_%` tables whose leading FK column(s) are not the leading columns of any valid index, exactly one row: `lab_fk_child`, `lab_fk_child_parent_fk`, `parent_id`. After the rollback the service checks through `JdbcTemplate` that `lab_fk_parent` still has 1 000 rows, `lab_fk_child` still has 50 000 rows and no `lab_fk_idx_%` index exists in `pg_indexes`, reporting `rows unchanged after request` true in every experiment. The SQL each step ran is captured from the trace SQL events through `fkIndexSqlCapture`; each step is an `OBSERVED` note with `data.fkStep`, the captured SQL, the child counters before and after with their deltas and the deleted rows (or the missing rows of the catalog query), followed by a rollback note and a final checked note with `data.calculations`.

| Scenario | Kind | What PostgreSQL observed |
| --- | --- | --- |
| `no-index` | BREAK | DELETE childless parent 501 without an index on `parent_id`: child `seq_scan` delta 1, `idx_scan` delta 0, deleted rows 1 |
| `with-index` | FIX | `CREATE INDEX ... (parent_id)` inside the transaction: child `seq_scan` delta 0, `idx_scan` delta 1, deleted rows 1 |
| `batch-delete` | COMPARE | 20 childless parents deleted without an index: `seq_scan` delta 20, `idx_scan` delta 0; with the index: `seq_scan` delta 0, `idx_scan` delta 20; deleted rows 20 each |
| `find-missing` | COMPARE | catalog query over `pg_constraint` and `pg_index`: 1 row, `lab_fk_child`, `lab_fk_child_parent_fk`, `parent_id` |

See the [definition](../backend/src/main/resources/laboratories/labs/fk-index.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/fk-index.tr.json).

## Refresh Token Rotation Lab (Security)

SEC-01 uses the isolated `lab_sec_refresh_token` table from Flyway V16. Responses and traces show masked token prefixes.

| Experiment | Observed behavior |
| --- | --- |
| `rotation` | T1 and T2 become ROTATED, and T3 is ACTIVE. T3 links through T2 to T1. |
| `reuse-detection` | Replaying T1 revokes both family rows. T2 is rejected as REVOKED. |
| `expired` | T1 yields EXPIRED and remains the only row, with status ACTIVE. |
| `concurrent-rotation` | C waits for B to commit. B updates one row, and C updates zero after PostgreSQL rechecks ACTIVE. The winner’s child stays active. |

The first three scenarios roll back. The race commits the seed and winner and then deletes its family in a committed cleanup. Every scenario checks on a fresh connection that zero rows remain for its family.

See the [definition](../backend/src/main/resources/laboratories/labs/refresh-token.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/refresh-token.tr.json).

## Permission Matrix Lab (Security)

SEC-02 is a read-only role/permission matrix built from the real `role`, `permission` and `role_permission` rows and the real `@PreAuthorize` rules. It writes no row and adds no migration; only role and permission codes are read, never users.

| Experiment | Observed behavior |
| --- | --- |
| `role-permissions` | 8 roles × 14 permissions, 47 true cells. SUPER_ADMIN has all 14 permissions; GUEST has only PRODUCT_READ. |
| `endpoint-access` | The 9 real `@PreAuthorize` endpoints × 8 roles. MANAGER may call every endpoint except `DELETE /api/v1/products/{id}`; the reset endpoint is granted by `ROLE_` authority. |
| `role-vs-authority` | For ADMIN, `hasRole('ADMIN')` and `hasAuthority('ROLE_ADMIN')` are true and `hasAuthority('ADMIN')` is false; for GUEST all four expressions are false. |

Every experiment records two `OBSERVED` notes: the observed matrix in `data.matrix` (`title`, `rowHeader`, `columns`, `rows` of boolean cells) and the checked facts in `data.calculations`. Every value is computed at runtime with Spring Security's `DefaultMethodSecurityExpressionHandler` for the real JWT authorities; no controller method is invoked. Each request verifies that zero rows changed.

See the [definition](../backend/src/main/resources/laboratories/labs/permission-matrix.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/permission-matrix.tr.json).

## User Administration Lab (Security)

SEC-03 seeds ADMIN, MANAGER and VIEWER in lab-only tables with Flyway V17. Each request seeds its own users under a fresh run ID and records a before matrix, an audit decision for each operation, an after matrix and a checked note.

| Experiment | Observed behavior |
| --- | --- |
| `assign-role` | Alice grants MANAGER to Dave. One request is allowed and one audit row is recorded. |
| `privilege-escalation` | Bob is denied ADMIN grants to himself and Carol, then grants VIEWER to Dave. Three audit rows are recorded. |
| `last-admin-guard` | Alice revokes Erin's ADMIN and Erin receives LAST_ADMIN when revoking Alice's ADMIN. Two audit rows are recorded and Alice remains ADMIN. |
| `self-lockout` | Alice receives SELF_LOCKOUT when revoking her own ADMIN. One audit row is recorded and Alice remains ADMIN. |

For the race, two READ COMMITTED transactions lock the run's ADMIN memberships in username order with `SELECT FOR UPDATE`. The observer confirms the second transaction is blocked before the first commits. The second then sees the surviving membership and denies its removal. After rollback or committed cleanup, a freshly borrowed connection verifies zero user and audit rows for the run.

See the [definition](../backend/src/main/resources/laboratories/labs/user-admin.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/user-admin.tr.json).

## Security Scenario Playground (Security)

SEC-04 runs twenty checks in memory. Each experiment records an expected and observed decision matrix and a final note with the five checked calculations.

| Experiment | Observed behavior |
| --- | --- |
| `jwt` | NimbusJwtDecoder accepts the valid HS256 token and rejects the expired, incorrectly signed, unsigned and wrong-issuer tokens. |
| `password` | The delegating encoder selects a password encoder by prefix and recommends upgrading {noop}. BCrypt rejects 73 bytes on encode and matches those bytes against the hash of the first 72. |
| `url-matching` | The matcher distinguishes a trailing slash, letter case and HTTP method. The firewall rejects the encoded path. |
| `cors-csrf` | The CORS processor checks origins and preflight methods. A constant-time comparison detects a wrong CSRF token. |

See the [definition](../backend/src/main/resources/laboratories/labs/security-playground.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/security-playground.tr.json).

## Brute-force and Rate Limiting (Security)

SEC-05 runs four experiments with fresh in-memory state and a fixed clock. The trace includes an observed decision matrix and a final note with checked calculations.

| Experiment | Observed behavior |
| --- | --- |
| `lockout` | Five wrong passwords give BadCredentialsException. The correct password gives LockedException during lockout and authenticates after 15 minutes and one second, clearing the failure count. |
| `token-bucket` | Five requests pass immediately and two pass after two seconds. Rejections report HTTP 429 and a Retry-After of one second. |
| `distributed` | Each username gets one simulated failure. The per-user guard blocks zero attempts and the per-IP guard blocks five, starting at attempt six. |
| `user-enumeration` | The DAO provider raises BadCredentialsException and invokes PasswordEncoder.matches once for both a wrong password and an unknown user. |

See the [definition](../backend/src/main/resources/laboratories/labs/rate-limit.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/rate-limit.tr.json).

## OWASP Unsafe Lab (Security)

SEC-06 runs four OWASP flaws next to their fix. It exists only when the `unsafe-lab` profile sets `lab.unsafe-lab.enabled=true`, for example `--spring.profiles.active=education,unsafe-lab` on a local machine. The live demo runs `public-demo`, so the endpoint returns 404 and the lab is not in the catalog. The app refuses to start if `unsafe-lab` is combined with `public-demo` or `prod`.

The attack input is a fixed constant chosen by the lab. Queries run in read-only transactions on fake `lab_sec_unsafe_*` rows and are rolled back. The path traversal folder is temporary and deleted after each request.

| Experiment | Observed behavior |
| --- | --- |
| `sqli` | The concatenated query with `nobody' OR '1'='1` returns all three seeded rows. The PreparedStatement returns none. |
| `idor` | An id-only lookup returns Bob's order to Alice. The owner check returns no row, reported as 404. |
| `mass-assignment` | Binding `{"username":"mallory","role":"ADMIN"}` into an entity sets role ADMIN. The allow-list record keeps USER. Jackson 3 ignores unknown properties by default. |
| `path-traversal` | `base.resolve("../secret.txt")` reads a file outside the public folder. Normalizing and checking `startsWith(base)` rejects it. |

See the [definition](../backend/src/main/resources/laboratories/labs/unsafe-lab.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/unsafe-lab.tr.json).

## OAuth2 and OpenID Connect (Security)

SEC-07 runs against a local Keycloak realm. Follow the [local setup instructions](../docker/keycloak/README.md)
and start the backend with `--spring.profiles.active=education,keycloak`. The live demo omits the lab
from its catalog and returns 404 for the endpoint. Startup rejects enabling the lab with `public-demo`
or `prod`.

| Experiment | Observation |
|---|---|
| `discovery` | The issuer publishes its metadata, JWKS address, grant types, and PKCE methods. |
| `client-credentials` | The lab verifies an RS256 service token against the issuer’s JWKS and displays a masked token. |
| `role-mapping` | Spring evaluates admin and viewer role checks for two fake local users. |
| `pkce` | The offline S256 check reproduces the RFC 7636 result and validates a new verifier’s format. |

See the [lab definition](../backend/src/main/resources/laboratories/labs/oidc.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/oidc.tr.json).

## JWKS and Signing Key Rotation (Security)

SEC-08 generates fresh 2048-bit RSA keys in memory. The live catalog runs four experiments through `GET /api/v1/labs/security/jwks/{experiment}`.

| Experiment | Observation |
|---|---|
| `public-key-set` | The published set contains the public RSA fields. Only the matching public key verifies the token. |
| `rotation` | The overlap accepts K1 and K2. A hard switch to K2 rejects a still-unexpired K1 token. |
| `jwks-cache` | Three known-key decodes use one fetch. The new kid adds one fetch. The rate limiter blocks twelve additional refreshes within the same window. |
| `algorithm-confusion` | The RS256-pinned decoder accepts the intact RS256 token and rejects HS256, an unsigned JWT, and a tampered payload. |

Keep the overlap at least as long as the maximum token lifetime plus the maximum JWKS cache time. See the [lab definition](../backend/src/main/resources/laboratories/labs/jwks-rotation.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/jwks-rotation.tr.json).

## Scheduler Control Center (Background & Caching)

SCH-01 is available through `GET /api/v1/labs/scheduling/{experiment}`. Each scenario reports live observations in a matrix and checks them in the calculations tab.

| Experiment | What to observe |
|---|---|
| `registry` | Read the registered methods and trigger types from Spring’s live registry. |
| `cron` | Follow a weekday schedule across a weekend. Compare Berlin’s missing spring 02:30 and two autumn 02:30 matches with daily runs in UTC. |
| `rate-vs-delay` | Compare the next times for fixed rate and fixed delay when each run takes three seconds and the period is two seconds. |
| `thread-pool` | Hold job A and check whether B queues or starts with one and two scheduler workers. |
| `failure` | Spring repeats the job after an exception. The JDK future completes exceptionally and subsequent runs are suppressed. |
| `single-runner` | Two PostgreSQL transactions try the same advisory lock. B can acquire it after A commits. |

Spring Boot’s default scheduler pool size is one. When long-running jobs starve others, start by increasing scheduler capacity. Adding `@Async` to every job changes when the scheduler considers the work complete. See the [lab definition](../backend/src/main/resources/laboratories/labs/scheduler-control-center.json) and [Turkish overlay](../backend/src/main/resources/laboratories/labs/i18n/scheduler-control-center.tr.json).

## Planned curriculum

The roadmap covers Java fundamentals, Spring, persistence and transactions, security, scheduling and caching, distributed systems, engineering practices, production incidents, interviews, and learning paths. The [Turkish catalog](LABORATORY_CATALOG.tr.md) retains the full numbered scenario inventory. Follow the [roadmap issue](https://github.com/unknown1fsh/java-deep-lab/issues/32) for implementation status.
