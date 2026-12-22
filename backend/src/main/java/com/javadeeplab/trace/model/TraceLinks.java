package com.javadeeplab.trace.model;

/**
 * Links from a learning trace to external tools (TE-04).
 *
 * @param jaegerTraceUrl URL template with a {@code {traceId}} placeholder, or {@code null} when the OpenTelemetry
 *     bridge is off and there is nothing to link to
 */
public record TraceLinks(String jaegerTraceUrl) {}
