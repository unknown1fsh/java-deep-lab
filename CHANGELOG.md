# Changelog

This project follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/) and uses [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

### Added

- The self-invocation trap lab (AOP-01): fresh child contexts with `@EnableAspectJAutoProxy` and `@EnableTransactionManagement` show that a call through the Spring proxy runs an `@Around @Audited` advice, `this.inner()` skips the proxy and the advice while `inner()` still executes, an injected `ObjectProvider` self proxy routes the call through the proxy again, and `@Transactional(REQUIRES_NEW)` on a self-invoked method begins 0 transactions with `isActualTransactionActive()` false until `outerTxViaProxy()` calls it through the proxy for 1 transaction and active true; every experiment records call steps in `data.calls` and facts in the Calculations tab (#108).
- The bean dependency graph lab (SC-01): the real running `ApplicationContext` is read as a bean graph with sorted nodes, real dependency edges including `RaceController` to `RaceService`, and checked facts in the Calculations tab, while two fresh child contexts show singleton vs prototype scopes (a directly injected prototype stays frozen inside its holder, `ObjectProvider.getObject()` returns a new instance), a constructor cycle failing with `BeanCurrentlyInCreationException` and `@Lazy` on one side breaking it; every experiment records `data.beanGraph` and `OBSERVED` notes (#106).
- The thread timeline and deterministic race condition lab (CC-01): real platform threads increment a shared counter and a `CyclicBarrier` forces both to read before either writes, so the lost update happens on every run (expected 2, actual 1); `synchronized (lock)` and `AtomicInteger.incrementAndGet()` show the fixes reaching 2, and four unsynchronized threads lose a run-dependent number of 40 000 plain `counter++` increments. Every step is recorded in `data.threads` with its real global order and the facts are listed in the Calculations tab (#101).
- The virtual vs platform threads lab (CC-02): real virtual threads and a bounded platform-thread pool run the same work in the server JVM and both wall times are measured with `System.nanoTime()` — 2 000 tasks that each sleep 50 ms finish far faster on virtual threads while the fixed pool of 100 platform threads needs at least 1000 ms, 200 virtual threads report that they all are virtual and share between 1 and `availableProcessors` carrier platform threads, a CPU-bound loop takes about the same time on both because virtual threads do not make computation faster, and sleeping inside `synchronized` shows carrier pinning on JDK 21–23 next to the JEP 491 version fact on JDK 24+, with a one-experiment semaphore returning `409 VIRTUAL_THREADS_LAB_BUSY` and every observed fact listed in the Calculations tab (#103).
- The isolated JVM OOM & GC lab (JVM-01): a separate child JVM started with `-Xmx64m`, `-XX:+UseSerialGC` and `-Xlog:gc:stdout` from a temporary copy of one worker class file really runs out of memory and really garbage-collects, showing retained 1 MB arrays hitting `OutOfMemoryError: Java heap space` with exit code 3, the same 256 MB surviving through a four-array rolling window with exit code 0 and GC pauses, and unified GC log lines parsed into Young, Full and total pause milliseconds, with `JAVA_TOOL_OPTIONS`, `JDK_JAVA_OPTIONS` and `_JAVA_OPTIONS` removed from the child, a one-child semaphore returning `409 JVM_LAB_BUSY`, the command line and calculations in the trace (#99).
- The Java 21–25 features lab (MJ-02): version-aware experiments that run on both JDK 21 and JDK 25, showing `Runtime.version()` and which APIs exist in the running JVM, sealed shapes classified with Java 21 record patterns and `when` guards, sequenced collections against the pre-21 ways, and Java 24 `Gatherers.windowFixed(3)` and Java 25 `ScopedValue` detected and called by reflection, run for real when present and reported as `unavailable on Java N` with the required release when absent, with every fact listed in the Calculations tab (#97).
- The stream pipeline lab (MJ-01): real Java Stream pipelines observed as they run, showing that a stream without a terminal operation calls no lambda, that each element travels vertically through `filter` and `map`, that `limit(2)` stops pulling and leaves 5..8 untouched, that `sorted()` buffers every element before the first map, and that `filter(n > 3).findFirst()` makes 4 filter calls while `count()` makes 8, with the observed calls listed in the Pipeline and Calculations tabs (#95).
- The equals & hashCode lab (JC-04): a `Point` with no override, `equals` without `hashCode`, overriding both or using a record, a key mutated after insertion, and a constant `hashCode` with 1000 points in one bucket, computed by the server JVM and listed in the Calculations tab (#88).
- The HashMap internals lab (CO-01): a SIMULATED model of `java.util.HashMap`'s put path showing hash spreading and bucket indexes, colliding keys that form chains, and the 13th key that resizes the table from 16 to 32 and moves six entries, with `HashMap.newHashMap(13)` as the fix, checked against a real `HashMap` in the server JVM and listed in the Calculations tab (#91).
- The ArrayList capacity lab (CO-02): a SIMULATED model of `java.util.ArrayList`'s capacity growth showing the first add that allocates 10, 100 adds that grow 1.5× to 109 while copying 202 elements, `new ArrayList<>(0)` growing one step at a time, `new ArrayList<>(100)` and `ensureCapacity(100)` as fixes, and removes that never shrink until `trimToSize()`, checked against a real `ArrayList` in the server JVM and listed in the Calculations tab (#93).
- The BigDecimal Money lab (JC-03): `0.1 + 0.2` and a ten-times-`0.10` loop in `double`, `new BigDecimal(0.1)` against the String constructor and `valueOf`, `equals` against `compareTo`, a division that throws `ArithmeticException` and its fix, and the drift of `HALF_UP` against `HALF_EVEN`, computed by the server JVM and listed in a new Calculations tab (#86).
- The String Pool & Integer Cache lab (JC-02): `==` and `equals` on literals, `new String`, `intern()`, compile-time and run-time concatenation, and boxed `127` vs. `128`, answered by the server JVM, with the comparison shown in the Memory tab (#84).
- The first Java Core lab, Pass-by-Value (JC-01): `swap()`, mutate vs. reassign and return-the-new-values run real Java code, and a new Memory tab draws the stack frames and heap objects of each call with the objects' real identity hashes (#79).
- Trace engine metrics in Actuator and a lab warning when events are dropped (TE-08).
- An optional OpenTelemetry bridge (`otel` profile) that exports requests over OTLP with the same trace id as the learning trace, and an "Open in Jaeger" link in the Inspector (TE-04).
- A WebSocket control channel that moves the threads of concurrency labs one step at a time, with run ownership per connection and cleanup of abandoned runs (TE-05).
- Simulated Tomcat connector and worker thread steps at the start of every trace, drawn in the execution graph as a separate `CONTAINER` node with a dotted border and a Simulated badge (TE-07).
- A hardened `public-demo` profile for an internet-facing demo: per-session trace isolation, rate limits with `429`, a request size limit, a scheduled data reset in place of the reset endpoint, security headers, and an OWASP ZAP baseline scan in CI (#38).
- A one-dyno Heroku deployment for the public demo: the frontend is served from the Spring Boot jar (one origin, client-route fallback, hashed assets cached for a year), `DATABASE_URL` and `PORT` are read at startup, CI builds and smoke-tests the deploy image under a 512 MB limit, and `main` deploys to Heroku with a live Playwright smoke test (#37).
- The public demo is live at [javadeeplab.dev](https://javadeeplab.dev), on Heroku with automatic TLS, and the READMEs link to it (#37).
- A Heroku cost guard, hourly and before every deploy: anything outside the approved setup or a low or expiring credit puts the demo in maintenance mode with 0 dynos, and can delete paid add-ons. A monthly cap stops the demo before one calendar month can cost more than its $13 credit (#37).
- Protection mode for the public demo: a flood, many rate-limited clients or a burst of failed logins puts the whole site behind a bilingual maintenance page (`503`, `Retry-After`) until the traffic has been quiet for 10 minutes (#37).

### Fixed

- Heroku image: the Dockerfile moved to the repo root (Heroku builds from the Dockerfile's folder), and the JVM runs a fixed 256 MB heap after a RAM percentage overshot the 512 MB dyno quota (R14) (#37).
- A client that closes an SSE stream is no longer logged as an unhandled server error (#37).
- A `ResponseStatusException` (for example an unknown trace id) now keeps its status in the problem response instead of becoming a `500`.

## [0.1.0] - 2026-12-20

### Added

- Product CRUD Lab with 14 runnable scenarios covering validation, authentication, authorization, pagination, transaction rollback, and optimistic locking.
- Live execution graphs, per-request timelines, trace replay, real SQL, entity changes, source browsing, and mentor notes.
- English by default with a Turkish language switch, localized lab content, and bilingual guides and demos.
- PowerShell and Bash database setup and diagnostics, plus a Docker-free backend test profile backed by a dedicated local PostgreSQL database.
- CI checks for backend and frontend tests, Java and TypeScript trace compatibility, browser scenarios, documentation links, and CodeQL.
- MIT licensing and contribution and security reporting guides.

### Changed

- Enabled keyboard navigation for trace inspection and replay, improved text contrast, and added an axe check for the lab workspace.
- Deferred the lab and timing chart from the homepage bundle while keeping Monaco behind the Source tab. Initial JavaScript fell from 385.20 kB to 162.47 kB gzip, and CI now enforces an initial bundle budget.
