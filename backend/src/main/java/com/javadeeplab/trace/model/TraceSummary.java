package com.javadeeplab.trace.model;

import java.time.Instant;

/** Lightweight description of a stored trace, used by trace lists and the replay picker. */
public record TraceSummary(
        String traceId,
        String labSessionId,
        String laboratoryId,
        String scenarioId,
        String httpMethod,
        String path,
        Integer httpStatus,
        Long durationMicros,
        int eventCount,
        int sqlCount,
        Instant startedAt,
        boolean completed) {
}
