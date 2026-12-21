package com.javadeeplab.trace.service;

import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceSummary;

/**
 * Bounded in-memory store of recent traces (for replay and export). Not a database on purpose:
 * traces are ephemeral learning artefacts, and memory is capped by {@code lab.trace.max-traces}
 * × {@code lab.trace.max-events-per-trace}.
 */
@Component
public class TraceStore {

    private final Map<String, StoredTrace> traces = new ConcurrentHashMap<>();
    private final ConcurrentLinkedDeque<String> insertionOrder = new ConcurrentLinkedDeque<>();
    private final AtomicLong droppedByLimit = new AtomicLong();
    private final AtomicLong droppedWithoutTrace = new AtomicLong();
    private final TraceProperties properties;
    private final Clock clock;

    @Autowired
    public TraceStore(TraceProperties properties) {
        this(properties, Clock.systemUTC());
    }

    TraceStore(TraceProperties properties, Clock clock) {
        this.properties = properties;
        this.clock = clock;
    }

    public void start(
            String traceId,
            String labSessionId,
            String laboratoryId,
            String scenarioId,
            String httpMethod,
            String path) {
        traces.put(
                traceId,
                new StoredTrace(traceId, labSessionId, laboratoryId, scenarioId, httpMethod, path, clock.instant()));
        insertionOrder.addLast(traceId);
        evictOverflow();
    }

    /** @return false when the event was dropped: the per-trace limit is reached or the trace is already gone. */
    public boolean append(TraceEvent event) {
        StoredTrace trace = traces.get(event.traceId());
        if (trace == null) {
            droppedWithoutTrace.incrementAndGet();
            return false;
        }
        boolean stored = trace.append(event, properties.maxEventsPerTrace());
        if (!stored) {
            droppedByLimit.incrementAndGet();
        }
        return stored;
    }

    /** Events lost because their trace reached {@code lab.trace.max-events-per-trace}. */
    public long droppedByLimit() {
        return droppedByLimit.get();
    }

    /** Events lost because their trace was evicted or cleared while the request was still running. */
    public long droppedWithoutTrace() {
        return droppedWithoutTrace.get();
    }

    public void complete(String traceId, int httpStatus, long durationMicros) {
        StoredTrace trace = traces.get(traceId);
        if (trace != null) {
            trace.complete(httpStatus, durationMicros);
        }
    }

    public Optional<List<TraceEvent>> events(String traceId) {
        return Optional.ofNullable(traces.get(traceId)).map(StoredTrace::snapshot);
    }

    public Optional<TraceSummary> summary(String traceId) {
        return Optional.ofNullable(traces.get(traceId)).map(StoredTrace::toSummary);
    }

    public List<TraceSummary> summaries(String labSessionId, int limit) {
        return traces.values().stream()
                .filter(t -> labSessionId == null || labSessionId.equals(t.labSessionId))
                .map(StoredTrace::toSummary)
                .sorted(Comparator.comparing(TraceSummary::startedAt).reversed())
                .limit(limit)
                .toList();
    }

    public int clear(String labSessionId) {
        List<String> ids = traces.values().stream()
                .filter(t -> labSessionId.equals(t.labSessionId))
                .map(t -> t.traceId)
                .toList();
        ids.forEach(this::remove);
        return ids.size();
    }

    public int size() {
        return traces.size();
    }

    /** Retention cleanup (NFR-010). */
    @Scheduled(fixedDelayString = "${lab.trace.cleanup-interval:60s}")
    public void evictExpired() {
        Instant threshold = clock.instant().minus(properties.retention());
        traces.values().stream()
                .filter(t -> t.startedAt.isBefore(threshold))
                .map(t -> t.traceId)
                .toList()
                .forEach(this::remove);
    }

    private void evictOverflow() {
        while (traces.size() > properties.maxTraces()) {
            String oldest = insertionOrder.pollFirst();
            if (oldest == null) {
                return;
            }
            traces.remove(oldest);
        }
    }

    private void remove(String traceId) {
        traces.remove(traceId);
        insertionOrder.remove(traceId);
    }

    private static final class StoredTrace {
        private final String traceId;
        private final String labSessionId;
        private final String laboratoryId;
        private final String scenarioId;
        private final String httpMethod;
        private final String path;
        private final Instant startedAt;
        private final List<TraceEvent> events = new ArrayList<>();
        private volatile Integer httpStatus;
        private volatile Long durationMicros;
        private volatile boolean completed;

        private StoredTrace(
                String traceId,
                String labSessionId,
                String laboratoryId,
                String scenarioId,
                String httpMethod,
                String path,
                Instant startedAt) {
            this.traceId = traceId;
            this.labSessionId = labSessionId;
            this.laboratoryId = laboratoryId;
            this.scenarioId = scenarioId;
            this.httpMethod = httpMethod;
            this.path = path;
            this.startedAt = startedAt;
        }

        private synchronized boolean append(TraceEvent event, int limit) {
            if (events.size() >= limit) {
                return false;
            }
            events.add(event);
            return true;
        }

        private synchronized List<TraceEvent> snapshot() {
            return List.copyOf(events);
        }

        private void complete(int status, long micros) {
            this.httpStatus = status;
            this.durationMicros = micros;
            this.completed = true;
        }

        private synchronized TraceSummary toSummary() {
            int sqlCount = (int)
                    events.stream().filter(e -> e.eventType() == EventType.SQL).count();
            return new TraceSummary(
                    traceId,
                    labSessionId,
                    laboratoryId,
                    scenarioId,
                    httpMethod,
                    path,
                    httpStatus,
                    durationMicros,
                    events.size(),
                    sqlCount,
                    startedAt,
                    completed);
        }
    }
}
