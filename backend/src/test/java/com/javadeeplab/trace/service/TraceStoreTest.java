package com.javadeeplab.trace.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;

class TraceStoreTest {

    /** maxTraces = 3, maxEventsPerTrace = 2, retention = 30m. */
    private final TraceProperties properties = TraceSanitizerTest.properties(100);

    @Test
    void evictsOldestTraceWhenCapacityIsExceeded() {
        TraceStore store = new TraceStore(properties);
        for (int i = 1; i <= 4; i++) {
            store.start("t" + i, "s1", null, null, "GET", "/api/v1/products");
        }

        assertThat(store.size()).isEqualTo(3);
        assertThat(store.events("t1")).isEmpty();
        assertThat(store.events("t4")).isPresent();
    }

    @Test
    void dropsEventsBeyondPerTraceLimit() {
        TraceStore store = new TraceStore(properties);
        store.start("t1", "s1", null, null, "GET", "/api/v1/products");

        assertThat(store.append(event("t1", 1))).isTrue();
        assertThat(store.append(event("t1", 2))).isTrue();
        assertThat(store.append(event("t1", 3))).isFalse();
        assertThat(store.events("t1"))
                .hasValueSatisfying(events -> assertThat(events).hasSize(2));
    }

    @Test
    void ignoresEventsOfUnknownTraces() {
        assertThat(new TraceStore(properties).append(event("missing", 1))).isFalse();
    }

    @Test
    void evictsExpiredTraces() {
        MutableClock clock = new MutableClock(Instant.parse("2026-01-01T00:00:00Z"));
        TraceStore store = new TraceStore(properties, clock);
        store.start("t1", "s1", null, null, "GET", "/api/v1/products");

        clock.advance(Duration.ofMinutes(31));
        store.evictExpired();

        assertThat(store.size()).isZero();
    }

    @Test
    void clearsOnlyTheGivenSession() {
        TraceStore store = new TraceStore(properties);
        store.start("t1", "s1", null, null, "GET", "/a");
        store.start("t2", "s2", null, null, "GET", "/b");

        assertThat(store.clear("s1")).isEqualTo(1);
        assertThat(store.summaries("s2", 10)).extracting("traceId").containsExactly("t2");
        assertThat(store.summaries("s1", 10)).isEmpty();
    }

    private static TraceEvent event(String traceId, int sequence) {
        return TraceEvent.builder()
                .traceId(traceId)
                .sequence(sequence)
                .eventType(EventType.NOTE)
                .build();
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
