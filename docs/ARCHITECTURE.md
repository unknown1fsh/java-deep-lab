English · [Türkçe](ARCHITECTURE.tr.md)

# Architecture

Java Deep Lab runs real HTTP requests through a Spring Boot backend and PostgreSQL. A React and TypeScript workspace uses REST for catalog and scenario requests and server-sent events for live trace playback.

```mermaid
flowchart LR
    Learner --> Workspace[React workspace]
    Workspace -->|REST| API[Spring Boot API]
    API -->|SSE| Workspace
    API -->|JPA and JDBC| DB[(PostgreSQL)]
```

## Backend boundaries

Controllers bind requests and return DTOs. Services own business logic and transaction boundaries. Repositories handle persistence, while MapStruct maps between DTOs and entities. ArchUnit verifies that controllers avoid direct repository access and entity responses, service implementations are used through their interfaces, shared code stays independent of features, and modules remain acyclic.

| Package | Responsibility |
| --- | --- |
| `ecommerce.product` | Product API, service, mappings, entities, and repositories |
| `identity` | Authentication, authorization, demo accounts |
| `laboratory` | Catalog, localized lab definitions, reset and source browsing |
| `trace` | Runtime instrumentation, event storage, streaming and replay |
| `shared` | Common configuration, localization and API error handling |

## Request lifecycle

A servlet filter opens a trace before Spring Security runs. DispatcherServlet resolves a handler and request arguments. A controller delegates to the service proxy, which sets the transaction boundary. Repository calls pass through Hibernate and JDBC to PostgreSQL. Response advice and the trace filter capture the return path. For event provenance and hooks, see [Learning Trace Engine](LEARNING_TRACE_ENGINE.md).

## Profiles

| Profile | Purpose |
| --- | --- |
| `education` | Local learning with active tracing, demo accounts, OpenAPI UI, and reset |
| `prod` | Runs without the education stream, demo seeding, OpenAPI UI, or reset |
| `test` | Integration tests with Testcontainers by default or a dedicated local test database via `-Plocal-db` |

See [local setup](LOCAL_SETUP.md) for ports and startup commands.
