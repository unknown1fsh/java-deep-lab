package com.javadeeplab.trace.model;

import java.time.Instant;
import java.util.Map;

import lombok.Builder;

/**
 * One observable step of a request execution. See docs/LEARNING_TRACE_ENGINE.md for field semantics.
 * <p>
 * Immutable; built through {@link #builder()} and completed (ids, sequence, thread) by {@code TraceRecorder}.
 */
@Builder(toBuilder = true)
public record TraceEvent(
        long id,
        String traceId,
        String spanId,
        String parentSpanId,
        int sequence,
        String labSessionId,
        String laboratoryId,
        String scenarioId,
        EventType eventType,
        Layer layer,
        String title,
        String className,
        String methodName,
        Instant timestamp,
        Long durationMicros,
        String threadName,
        String inputSummary,
        String outputSummary,
        TraceStatus status,
        String annotation,
        String transactionId,
        String transactionStatus,
        String sqlStatement,
        String queryParameters,
        String explanation,
        String educationalNote,
        String sourceReference,
        ObservationType observationType,
        Map<String, Object> data) {
}
