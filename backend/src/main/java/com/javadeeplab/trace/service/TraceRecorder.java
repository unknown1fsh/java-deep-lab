package com.javadeeplab.trace.service;

import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;

/**
 * Single entry point for every instrumentation hook. Completes an event with identity, ordering and thread data,
 * stores it and hands it to the stream. Events produced outside a traced request (startup, Flyway, schedulers)
 * are silently ignored — there is nobody to show them to.
 */
@Component
public class TraceRecorder {

    private final AtomicLong globalIds = new AtomicLong();
    private final TraceStore store;
    private final TraceStreamService stream;
    private final TraceSanitizer sanitizer;
    private final boolean enabled;

    public TraceRecorder(
            TraceStore store, TraceStreamService stream, TraceSanitizer sanitizer, TraceProperties properties) {
        this.store = store;
        this.stream = stream;
        this.sanitizer = sanitizer;
        this.enabled = properties.enabled();
    }

    public boolean isActive() {
        return enabled && TraceContextHolder.current().isPresent();
    }

    /** Every event the hooks produced, including the ones dropped later. */
    public long producedEvents() {
        return globalIds.get();
    }

    public TraceSanitizer sanitizer() {
        return sanitizer;
    }

    /** Convenience factory: an OBSERVED event of the given type and layer. */
    public static TraceEvent.TraceEventBuilder event(EventType type, Layer layer, String title) {
        return TraceEvent.builder()
                .eventType(type)
                .layer(layer)
                .title(title)
                .status(TraceStatus.INFO)
                .observationType(ObservationType.OBSERVED);
    }

    public void record(TraceEvent.TraceEventBuilder builder) {
        if (!enabled) {
            return;
        }
        TraceContextHolder.current().ifPresent(context -> record(context, builder));
    }

    private void record(TraceContext context, TraceEvent.TraceEventBuilder builder) {
        TraceEvent draft = builder.build();
        TraceEvent event = draft.toBuilder()
                .id(globalIds.incrementAndGet())
                .traceId(context.getTraceId())
                .labSessionId(context.getLabSessionId())
                .laboratoryId(context.getLaboratoryId())
                .scenarioId(context.getScenarioId())
                .sequence(context.nextSequence())
                .spanId(draft.spanId() != null ? draft.spanId() : context.newSpanId())
                .parentSpanId(draft.parentSpanId() != null ? draft.parentSpanId() : context.currentSpanId())
                .timestamp(draft.timestamp() != null ? draft.timestamp() : Instant.now())
                .threadName(Thread.currentThread().getName())
                .transactionId(draft.transactionId() != null ? draft.transactionId() : context.currentTransactionId())
                .inputSummary(sanitizer.truncate(draft.inputSummary()))
                .outputSummary(sanitizer.truncate(draft.outputSummary()))
                .sourceReference(
                        draft.sourceReference() != null
                                ? draft.sourceReference()
                                : sourceReference(draft.className(), draft.methodName()))
                .build();
        if (event.eventType() == EventType.SQL) {
            context.getSqlCount().incrementAndGet();
        }
        if (store.append(event)) {
            stream.publish(event);
        } else {
            stream.reportDropped(event.labSessionId());
        }
    }

    private static String sourceReference(String className, String methodName) {
        if (className == null || !className.startsWith("com.javadeeplab.")) {
            return null;
        }
        return methodName == null ? className : className + "#" + methodName;
    }
}
