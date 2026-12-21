package com.javadeeplab.trace.service;

import java.util.function.ToDoubleFunction;

import org.springframework.stereotype.Component;

import com.javadeeplab.trace.config.TraceProperties;

import io.micrometer.core.instrument.FunctionCounter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;

/**
 * Health of the trace engine itself (TE-08), published under {@code /actuator/metrics/lab.trace.*}. The services keep
 * their own counters; this class only exposes them.
 */
@Component
public class TraceMetrics implements MeterBinder {

    static final String PRODUCED = "lab.trace.events.produced";
    static final String DROPPED = "lab.trace.events.dropped";
    static final String EMITTERS = "lab.trace.stream.emitters";
    static final String QUEUE_SIZE = "lab.trace.stream.queue.size";
    static final String QUEUE_CAPACITY = "lab.trace.stream.queue.capacity";
    static final String STORED_TRACES = "lab.trace.store.traces";
    static final String STORE_CAPACITY = "lab.trace.store.capacity";

    private final TraceRecorder recorder;
    private final TraceStore store;
    private final TraceStreamService stream;
    private final TraceProperties properties;

    public TraceMetrics(
            TraceRecorder recorder, TraceStore store, TraceStreamService stream, TraceProperties properties) {
        this.recorder = recorder;
        this.store = store;
        this.stream = stream;
        this.properties = properties;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        FunctionCounter.builder(PRODUCED, recorder, TraceRecorder::producedEvents)
                .description("Trace events produced by the instrumentation hooks, dropped ones included")
                .baseUnit("events")
                .register(registry);
        dropped(registry, "stream_queue", stream, TraceStreamService::droppedEvents);
        dropped(registry, "trace_limit", store, TraceStore::droppedByLimit);
        dropped(registry, "trace_gone", store, TraceStore::droppedWithoutTrace);

        Gauge.builder(EMITTERS, stream, TraceStreamService::activeSubscribers)
                .description("Browsers connected to the live trace stream")
                .register(registry);
        Gauge.builder(QUEUE_SIZE, stream, TraceStreamService::queuedEvents)
                .description("Events waiting for the stream dispatcher")
                .baseUnit("events")
                .register(registry);
        Gauge.builder(QUEUE_CAPACITY, properties, TraceProperties::streamQueueCapacity)
                .description("Stream queue limit; the oldest event is dropped beyond it")
                .baseUnit("events")
                .register(registry);
        Gauge.builder(STORED_TRACES, store, TraceStore::size)
                .description("Traces kept in memory for replay")
                .register(registry);
        Gauge.builder(STORE_CAPACITY, properties, TraceProperties::maxTraces)
                .description("Trace store limit; the oldest trace is evicted beyond it")
                .register(registry);
    }

    private static <T> void dropped(MeterRegistry registry, String reason, T source, ToDoubleFunction<T> count) {
        FunctionCounter.builder(DROPPED, source, count)
                .description("Trace events lost, by reason")
                .baseUnit("events")
                .tag("reason", reason)
                .register(registry);
    }
}
