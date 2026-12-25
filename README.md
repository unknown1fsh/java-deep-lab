**English** · [Türkçe](README.tr.md)

# Java Deep Lab

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/banner-en-dark.svg">
  <img src="docs/images/banner-en-light.svg" alt="Java Deep Lab, from request to database" width="100%">
</picture>

Run real Spring Boot requests, follow them from the servlet layer to PostgreSQL, and see exactly when SQL runs.

[![CI](https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml/badge.svg)](https://github.com/unknown1fsh/java-deep-lab/actions/workflows/ci.yml) [![MIT](https://img.shields.io/badge/license-MIT-blue)](LICENSE) [![Live demo](https://img.shields.io/badge/live%20demo-javadeeplab.dev-2ea44f)](https://javadeeplab.dev)

**Try it live:** [javadeeplab.dev](https://javadeeplab.dev). The public demo resets its data every 15 minutes.

<!-- section:demo -->
## See a request run

![Product CRUD Lab running PATCH, inspecting SQL and replaying the trace](docs/images/demo-en.gif)

<!-- section:audience -->
## Who it is for

For experienced Java developers investigating framework behavior, senior and lead candidates preparing for technical interviews, and teams practicing incident diagnosis with synthetic data.

<!-- section:evidence -->
## What you can inspect

| 🧭 Execution graph | ⏯ Trace playback | 🧾 SQL and entity state |
| --- | --- | --- |
| Follow one request across the application layers. | Step through captured events and inspect which layer acted. | See actual statements, bound parameters when safe, and entity changes. |

| Evidence | Meaning |
| --- | --- |
| 🟢 `OBSERVED` | A runtime hook recorded the event. |
| 🟡 `INFERRED` | The event follows from recorded evidence. |
| 🔵 `SIMULATED` | The event is a teaching illustration. |

<!-- section:scenarios -->
## Break, understand, fix

| Break · 403 | Understand · 409 and rollback | Fix · PATCH and dirty checking |
| --- | --- | --- |
| ![403](docs/images/forbidden-en.png) | ![409](docs/images/rollback-en.png) | ![PATCH](docs/images/patch-en.png) |

See authorization fail before SQL. Inspect a unique constraint violation and rollback, then run a PATCH that changes only the price.

<!-- section:architecture -->
## How it works

![Request flow](docs/images/request-flow.svg)

```mermaid
flowchart LR
    UI["React workspace"] -->|REST| API["Spring Boot"]
    API -->|JPA / JDBC| DB[("PostgreSQL")]
    API -->|SSE| UI
```

```mermaid
flowchart LR
    A["Runtime hook"] --> B["Trace event"]
    B --> C["Trace store"]
    C --> D["Live stream and replay"]
```

<!-- section:catalog -->
## Laboratory catalog

| Area | Runnable labs |
| --- | --- |
| Spring MVC and CRUD | 🟢 Product CRUD, including DTO mapping, security and version conflicts |
| Java Core | 🟢 Pass-by-value, String pool and Integer cache, BigDecimal money, equals and hashCode |
| Collections | 🟢 HashMap internals, ArrayList capacity |
| Modern Java | 🟢 Stream pipeline, Java 21–25 features |
| JVM and concurrency | 🟢 Isolated JVM OOM and GC, race condition timeline, virtual vs platform threads |
| Spring Core | 🟢 Bean dependency graph, self-invocation trap, MapStruct generated code, custom validation |
| JPA and Hibernate | 🟢 Entity lifecycle, N+1 queries, dynamic query builder |
| Transactions and locking | 🟢 Propagation, isolation, rollback rules, optimistic locking |
| Security engineering, background jobs, caching, distributed systems and production incidents | ⚪ Planned |

**23 labs with 116 runnable scenarios**, all in English and Turkish. The Database and Transactions phase is in progress. See the [catalog](docs/LABORATORY_CATALOG.md) for every scenario and the [roadmap](https://github.com/unknown1fsh/java-deep-lab/issues/32) for phase and issue status.

<!-- section:setup -->
## Quick start

Start PostgreSQL 18 first. Install JDK 25 (or 21) and Node.js 24. Run the first command from the repository root and the next two in separate terminals.

```bash
bash scripts/setup-db.sh
(cd backend && ./mvnw spring-boot:run -Dspring-boot.run.profiles=education)
(cd frontend && npm ci && npm run dev)
```

On Windows PowerShell use `./scripts/setup-db.ps1` for database setup and `mvnw.cmd` for the backend. To diagnose setup, run `bash scripts/doctor.sh` or `./scripts/doctor.ps1`.

Open [http://127.0.0.1:5173](http://127.0.0.1:5173). Details → [Local setup](docs/LOCAL_SETUP.md).

<!-- section:comparison -->
## How it compares

| Format | Best suited to |
| --- | --- |
| Tutorial | Learning a concept through a guided explanation. |
| APM | Observing latency, errors, and dependencies in deployed services. |
| Java Deep Lab | Running controlled scenarios and connecting real runtime evidence to Spring, Hibernate, and SQL behavior. |

<!-- section:faq -->
## Frequently asked questions

**Do I need Docker?** Local PostgreSQL is enough. Run backend tests with `./mvnw verify -Plocal-db` from `backend`.

**Where do I find the demo credentials?** The local education profile seeds `admin`, `manager`, `customer`, and `auditor`. The synthetic password is `DeepLab!2026`.

**Can I run this profile on a public server?** Use `education` for local learning. The live demo at [javadeeplab.dev](https://javadeeplab.dev) uses the hardened `public-demo` profile.

<!-- section:contribute -->
## Contribute

[Contribution guide](CONTRIBUTING.md) · [Documentation index](docs/README.md) · [Contributors](https://github.com/unknown1fsh/java-deep-lab/graphs/contributors)

[![GitHub star history](https://api.star-history.com/svg?repos=unknown1fsh/java-deep-lab&type=Date)](https://www.star-history.com/#unknown1fsh/java-deep-lab&Date)

<!-- section:license -->
## License

[MIT](LICENSE)
