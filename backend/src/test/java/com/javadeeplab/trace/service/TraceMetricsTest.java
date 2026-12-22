package com.javadeeplab.trace.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.setup.MockMvcBuilders.standaloneSetup;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.controller.TraceController;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

/** TE-08: dropped events are counted by reason and the affected browser is told. */
class TraceMetricsTest {

    /** maxTraces = 3, maxEventsPerTrace = 2, streamQueueCapacity = 100. */
    private final TraceProperties properties = TraceSanitizerTest.properties(100);

    private final TraceStore store = new TraceStore(properties);
    private final TraceStreamService stream = new TraceStreamService(properties);
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @BeforeEach
    void bind() {
        TraceRecorder recorder = new TraceRecorder(store, stream, mock(TraceSanitizer.class), properties);
        new TraceMetrics(recorder, store, stream, properties).bindTo(registry);
    }

    @AfterEach
    void stop() {
        stream.stop();
    }

    @Test
    void countsDroppedEventsByReason() {
        store.start("t1", "s1", null, null, "GET", "/api/v1/products");
        for (int i = 1; i <= 5; i++) {
            store.append(event(i, "s1"));
        }
        store.clear("s1");
        store.append(event(6, "s1"));
        for (int i = 1; i <= 101; i++) {
            stream.publish(event(i, "s1"));
        }

        assertThat(dropped("trace_limit")).isEqualTo(3);
        assertThat(dropped("trace_gone")).isEqualTo(1);
        assertThat(dropped("stream_queue")).isEqualTo(1);
        assertThat(gauge(TraceMetrics.QUEUE_SIZE)).isEqualTo(100);
        assertThat(gauge(TraceMetrics.QUEUE_CAPACITY)).isEqualTo(100);
        assertThat(gauge(TraceMetrics.STORED_TRACES)).isZero();
        assertThat(gauge(TraceMetrics.STORE_CAPACITY)).isEqualTo(3);
    }

    @Test
    void tellsOnlyTheAffectedSessionHowManyEventsItLost() throws Exception {
        MockHttpServletResponse affected = subscribe("s1", null);
        MockHttpServletResponse other = subscribe("s2", null);
        assertThat(gauge(TraceMetrics.EMITTERS)).isEqualTo(2);

        stream.reportDropped("s1");
        stream.reportDropped("s1");
        stream.startDispatcher();

        awaitContent(affected, "event:dropped");
        assertThat(affected.getContentAsString()).contains("{\"total\":2}");
        assertThat(other.getContentAsString()).doesNotContain("event:dropped");
    }

    @Test
    void repeatsTheNoticeToAReconnectingBrowserButNotToAFreshOne() throws Exception {
        stream.reportDropped("s1");

        assertThat(subscribe("s1", "7").getContentAsString()).contains("event:dropped", "{\"total\":1}");
        assertThat(subscribe("s1", null).getContentAsString()).doesNotContain("event:dropped");
    }

    /** #38: every tab is a new session, so per-session replay buffers must not grow for the server's lifetime. */
    @Test
    void keepsReplayBuffersOnlyForTheMostRecentSessions() throws Exception {
        stream.startDispatcher();
        for (int i = 1; i <= 50; i++) {
            stream.publish(event(i, "s" + i));
        }
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (stream.queuedEvents() > 0 && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        Thread.sleep(50);

        assertThat(stream.replaySessions()).isEqualTo(properties.maxTraces());
        // The newest session still replays what its tab missed.
        assertThat(subscribe("s50", "0").getContentAsString()).contains("\"labSessionId\":\"s50\"");
        assertThat(subscribe("s1", "0").getContentAsString()).doesNotContain("\"labSessionId\":\"s1\"");
    }

    private MockHttpServletResponse subscribe(String session, String lastEventId) throws Exception {
        var request = get("/api/v1/traces/stream").param("session", session).with((MockHttpServletRequest r) -> {
            if (lastEventId != null) {
                r.addHeader("Last-Event-ID", lastEventId);
            }
            return r;
        });
        return standaloneSetup(new TraceController(stream, store, new TraceAccessPolicy(false, store), ""))
                .build()
                .perform(request)
                .andReturn()
                .getResponse();
    }

    private static void awaitContent(MockHttpServletResponse response, String expected) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (!response.getContentAsString().contains(expected)
                && Instant.now().isBefore(deadline)) {
            Thread.sleep(20);
        }
        assertThat(response.getContentAsString()).contains(expected);
    }

    private double dropped(String reason) {
        return registry.get(TraceMetrics.DROPPED)
                .tag("reason", reason)
                .functionCounter()
                .count();
    }

    private double gauge(String name) {
        return registry.get(name).gauge().value();
    }

    private static TraceEvent event(int sequence, String session) {
        return TraceEvent.builder()
                .id(sequence)
                .traceId("t1")
                .labSessionId(session)
                .sequence(sequence)
                .eventType(EventType.NOTE)
                .build();
    }
}
