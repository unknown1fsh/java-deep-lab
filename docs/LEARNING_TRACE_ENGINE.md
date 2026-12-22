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

## Simulated container steps (TE-07)

Tomcat's work before the first Servlet Filter (connector accept, HTTP parsing, worker thread hand-off) happens before any application code runs, so it cannot be observed. `TraceFilter` still explains it: every trace starts with two `NOTE` events in the `CONTAINER` layer, both marked `SIMULATED`. Only the worker thread name in them is real.

The execution graph draws a layer whose events are all simulated with a dotted purple border and a **Simulated** badge, distinct from the dashed border of inferred layers and the solid border of observed ones. The Inspector adds a note that the step was not measured. `layerObservation` in `frontend/src/lib/trace.ts` decides the style, and `durationByLayer` ignores simulated events.

The store buffers events for the timeline and replay. The workspace updates its execution graph from the selected event, with SQL, entity changes, source references and teaching notes available alongside it. Explanation text follows the request language.

## Session isolation (#38)

Locally every channel is readable, including `session=all`. The `public-demo` profile sets `lab.trace.session-isolation=true`. Then streaming, listing and clearing need a private session id of at least 24 characters, the shared `all` and `anonymous` channels are refused, and `GET /api/v1/traces/{id}` and its export answer `404` unless the request's `X-Lab-Session` header (or `session` query parameter, for the download link) is the session that produced the trace. `TraceAccessPolicy` enforces this; `PublicDemoProfileIntegrationTest` guards it.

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

## OpenTelemetry bridge and Jaeger (TE-04)

The learning trace is built for teaching; OpenTelemetry is what production tools speak. The `otel` profile connects the two: every request also becomes an OpenTelemetry trace, exported over OTLP/HTTP, and the learning trace uses the **same trace id**. The Inspector then shows an **Open in Jaeger** link next to the trace id.

```bash
# Jaeger all-in-one (single binary from jaegertracing.io, no Docker needed): OTLP on 4318, UI on 16686
./mvnw spring-boot:run -Dspring-boot.run.profiles=education,otel
```

| Setting | Default with `otel` |
| --- | --- |
| `LAB_OTLP_TRACES_ENDPOINT` | `http://localhost:4318/v1/traces` |
| `LAB_JAEGER_URL` | `http://localhost:16686` |

- **Off by default.** Without the profile, `management.opentelemetry.enabled` and `management.tracing.export.enabled` are false: the SDK is a no-op, no exporter exists, nothing is sent and no collector or Jaeger is needed. `GET /api/v1/traces/links` answers `{"jaegerTraceUrl": null}` and the Inspector shows no link.
- **How the ids match.** `TraceFilter` runs inside Spring Boot's `ServerHttpObservationFilter`, so the request's server span is already current; the learning trace takes its trace id, and `X-Trace-Id` is the id Jaeger shows.
- **Incoming `traceparent`.** A request that continues a caller's trace keeps the caller's id in OpenTelemetry, as distributed tracing should, but gets a fresh learning trace id. The trace store is keyed by trace id, and a caller-chosen id could otherwise overwrite another session's trace.
- Only spans are exported: no OTLP metrics or logs. `OpenTelemetryBridgeIntegrationTest` checks the matching ids with an in-memory exporter; `ProductCrudLabIntegrationTest#openTelemetryBridgeIsOffByDefault` checks the default.

## Lab control channel (TE-05)

Concurrency labs let the learner move real threads forward one step at a time. The browser opens a WebSocket at `/api/v1/lab-control` and sends JSON commands; the server answers each one with the run's state.

| Client sends | Server answers |
| --- | --- |
| *(on connect)* | `{"type":"ready","scenarios":["lost-update"],"idleTimeoutSeconds":120}` |
| `{"type":"start","scenario":"lost-update"}` | `{"type":"state","run":{…}}`: every thread parked at its first step |
| `{"type":"step","runId":"…","thread":"A"}` | `{"type":"state","run":{…}}` after thread A ran exactly one step |
| `{"type":"cancel","runId":"…"}` | `{"type":"cancelled","runId":"…"}` |
| | `{"type":"expired","runId":"…"}` when an abandoned run was cleaned up |
| | `{"type":"error","code":"RUN_NOT_FOUND",…}` for a command that cannot run; the connection stays open |

A run is real platform threads, each parked on a semaphore at `Checkpoint.reach(step)`, so `jvmState` in the snapshot is the thread's actual `Thread.State` (`WAITING` while parked, `TERMINATED` once done). The reference scenario `lost-update` runs `counter++` on two threads; interleaving `A:read, B:read, A:write, B:write` ends with `counter = 1` and the verdict `LOST_UPDATE`.

- **Ownership:** a run belongs to the WebSocket connection that started it. Another connection, even from the same lab session, gets `RUN_NOT_FOUND`, the same answer as for a run that does not exist, so run ids cannot be probed. The handshake accepts only the CORS origins and the page's own origin.
- **Cleanup:** closing the connection stops its runs at once. A run without a command for `lab.stepper.idle-timeout` (2 minutes) is stopped, its threads are interrupted, and the client receives `expired`. A finished run is released immediately. A step that does not finish within `lab.stepper.step-timeout` (2 seconds) stops the run for good. Stepping, cancelling and expiry share one lock per run, so a run is never stopped in the middle of a step.
- **Limits:** `lab.stepper.max-runs-per-connection` (3) and `lab.stepper.max-runs` (40 across the server), because every run owns real threads, and `lab.stepper.max-starts-per-minute` (20 per connection, `RATE_LIMITED`) so start/cancel loops cannot churn threads. Commands larger than `lab.stepper.max-message-bytes` are refused.

Plain WebSocket is used instead of STOMP: one client per run and no topic to fan out, so a broker would add a protocol layer and nothing else. `frontend/src/lib/labControl.ts` is the typed client. `StepperServiceImplTest` and `LabControlWebSocketIntegrationTest` cover the timeout and ownership rules.

## Sensitive data and contract compatibility

Keep sensitive fields masked in events and exports. When adding an event, verify that its provenance is accurate and update Java and TypeScript types and fixtures together. See the [trace contract](../contract/trace/README.md) for the fixture workflow.
