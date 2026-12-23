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

## Planned curriculum

The roadmap covers Java fundamentals, Spring, persistence and transactions, security, scheduling and caching, distributed systems, engineering practices, production incidents, interviews, and learning paths. The [Turkish catalog](LABORATORY_CATALOG.tr.md) retains the full numbered scenario inventory. Follow the [roadmap issue](https://github.com/unknown1fsh/java-deep-lab/issues/32) for implementation status.
