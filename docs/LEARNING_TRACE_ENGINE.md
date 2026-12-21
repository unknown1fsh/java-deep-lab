English · [Türkçe](LEARNING_TRACE_ENGINE.tr.md)

# Learning Trace Engine

The engine captures evidence from real Spring Boot requests and streams it to the lab workspace. Each event is marked `OBSERVED`, `INFERRED`, or `SIMULATED` according to where it came from.

## Correlation and event data

`TraceEvent` records the event ID, trace ID, span and parent span, sequence, layer, status, timing, thread, and optional input, output, transaction, SQL, entity, source, and teaching details. The response's `X-Trace-Id` identifies the request trace. `X-Lab-Session`, `X-Lab-Id`, and `X-Lab-Scenario` associate it with a workspace run.

## Instrumentation

| Source | Observations |
| --- | --- |
| Servlet filter and Spring Security observations | Request, response, authentication and authorization |
| MVC interceptor and request/response body advice | Handler selection, body read and serialization |
| Validation and exception handling | Rejected inputs and translated errors. Successful validation is inferred when a validated controller is entered. |
| AOP and transaction listeners | Layer calls, transaction start, commit and rollback |
| JDBC proxy and Hibernate lifecycle listeners | SQL, execution metadata, inserts, updates, deletes and changed fields |
| datasource-proxy lifecycle callbacks + HikariCP pool MBean | Connection checkout and return: wait and hold times, connection id, active/idle/total/awaiting pool snapshot (TE-06, `POOL` layer) |

The store buffers events for the timeline and replay. The workspace updates its execution graph from the selected event, with SQL, entity changes, source references and teaching notes available alongside it. Explanation text follows the request language.

## Export and import (TE-02)

`GET /api/v1/traces/{id}/export` downloads a trace as a JSON file (`java-deep-lab-trace/v1`: format, summary, events) — attach it to an issue or a mentoring discussion. The player's import button loads such a file back: it is validated against the trace contract (format string, enum fields, a single trace) and, on success, opens in replay mode with the same graph and timeline; the trace strip marks imported traces. A rejected file shows an error naming the problem, and the file never touches the timeline.

Masking happens when an event is recorded, never at export time, so an export can only contain what the live stream already showed. `ProductCrudLabIntegrationTest#traceExportCarriesEveryStoredEventAndStaysMasked` guards this.

## Engine health (TE-08)

The engine never blocks a request to deliver an event, so under load it drops events instead. Signed-in users can read its own metrics at `/actuator/metrics/{name}`:

| Metric | Meaning |
| --- | --- |
| `lab.trace.events.produced` | Events the instrumentation produced, dropped ones included |
| `lab.trace.events.dropped` | Lost events by `reason`: `stream_queue` (queue full, still stored for replay), `trace_limit` (per-trace limit reached), `trace_gone` (trace evicted or cleared mid-request) |
| `lab.trace.stream.emitters` | Browsers connected to the live stream |
| `lab.trace.stream.queue.size` / `.capacity` | Stream queue fill level |
| `lab.trace.store.traces` / `.capacity` | Trace store fill level |

A session that loses events also receives a `dropped` stream message with its running total, and the lab shows a warning that the trace is incomplete.

## Sensitive data and contract compatibility

Keep sensitive fields masked in events and exports. When adding an event, verify that its provenance is accurate and update Java and TypeScript types and fixtures together. See the [trace contract](../contract/trace/README.md) for the fixture workflow.
