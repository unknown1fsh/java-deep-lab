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

The store buffers events for the timeline and replay. The workspace updates its execution graph from the selected event, with SQL, entity changes, source references and teaching notes available alongside it. Explanation text follows the request language.

## Sensitive data and contract compatibility

Keep sensitive fields masked in events and exports. When adding an event, verify that its provenance is accurate and update Java and TypeScript types and fixtures together. See the [trace contract](../contract/trace/README.md) for the fixture workflow.
