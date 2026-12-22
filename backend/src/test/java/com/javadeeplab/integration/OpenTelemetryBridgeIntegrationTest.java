package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.service.TraceStore;

import io.opentelemetry.api.trace.SpanKind;
import io.opentelemetry.sdk.testing.exporter.InMemorySpanExporter;
import io.opentelemetry.sdk.trace.data.SpanData;

/**
 * The OpenTelemetry bridge (TE-04) with the {@code otel} profile on: every request becomes an OpenTelemetry trace,
 * and the learning trace uses the same trace id. Spans go to an in-memory exporter instead of OTLP, so no collector or
 * Jaeger is needed to run this test.
 */
@SpringBootTest(
        properties = {
            "management.tracing.export.otlp.enabled=false",
            "management.opentelemetry.tracing.export.schedule-delay=50ms",
            "lab.trace.jaeger-url=http://jaeger.test:16686/"
        })
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test", "otel"})
class OpenTelemetryBridgeIntegrationTest {

    private static final Duration WAIT = Duration.ofSeconds(10);

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private InMemorySpanExporter spans;

    @Autowired
    private TraceStore traceStore;

    @BeforeEach
    void forgetEarlierSpans() {
        spans.reset();
    }

    @Test
    void learningTraceAndOpenTelemetryTraceShareTheTraceId() throws Exception {
        String session = "otel-" + UUID.randomUUID().toString().substring(0, 8);
        String traceId = mvc.perform(get("/api/v1/products").header("X-Lab-Session", session))
                .andExpect(status().isUnauthorized())
                .andReturn()
                .getResponse()
                .getHeader("X-Trace-Id");

        assertThat(traceId).matches("[0-9a-f]{32}");
        assertThat(traceStore.summaries(session, 10))
                .singleElement()
                .satisfies(summary -> assertThat(summary.traceId()).isEqualTo(traceId));
        SpanData server = await().atMost(WAIT).until(() -> serverSpan(traceId), span -> span != null);
        assertThat(server.getAttributes().asMap().toString()).contains("/api/v1/products");
    }

    @Test
    void anIncomingTraceparentDoesNotChooseTheLearningTraceId() throws Exception {
        String chosen = "4bf92f3577b34da6a3ce929d0e0e4736";
        String traceId = mvc.perform(get("/api/v1/products")
                        .header("X-Lab-Session", "otel-propagated")
                        .header("traceparent", "00-" + chosen + "-00f067aa0ba902b7-01"))
                .andReturn()
                .getResponse()
                .getHeader("X-Trace-Id");

        // The OpenTelemetry trace continues the caller's trace, as distributed tracing should...
        await().atMost(WAIT).until(() -> serverSpan(chosen), span -> span != null);
        // ...but the trace store is keyed by trace id, so a caller-chosen id must never become the learning trace id.
        assertThat(traceId).matches("[0-9a-f]{32}").isNotEqualTo(chosen);
    }

    @Test
    void inspectorGetsTheJaegerLinkTemplate() throws Exception {
        mvc.perform(get("/api/v1/traces/links"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jaegerTraceUrl").value("http://jaeger.test:16686/trace/{traceId}"));
    }

    private SpanData serverSpan(String traceId) {
        List<SpanData> finished = spans.getFinishedSpanItems();
        return finished.stream()
                .filter(span -> span.getTraceId().equals(traceId) && span.getKind() == SpanKind.SERVER)
                .findFirst()
                .orElse(null);
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class InMemoryExport {

        /** Picked up by Spring Boot's span processor in place of the OTLP exporter. */
        @Bean
        InMemorySpanExporter inMemorySpanExporter() {
            return InMemorySpanExporter.create();
        }
    }
}
