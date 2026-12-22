package com.javadeeplab.trace.instrumentation;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.slf4j.MDC;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.LocaleResolver;

import com.javadeeplab.trace.config.TraceProperties;
import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceStore;
import com.javadeeplab.trace.service.TraceText;

import io.micrometer.tracing.Span;
import io.micrometer.tracing.Tracer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * First traced hop. Runs before Spring Security's {@code DelegatingFilterProxy} (order -100), so even requests that
 * security rejects (401/403) produce a trace.
 * <p>
 * It also runs after Spring Boot's {@code ServerHttpObservationFilter} (order HIGHEST_PRECEDENCE + 1), so when the
 * OpenTelemetry bridge is on (profile {@code otel}, TE-04) the request's span is already current and the learning
 * trace takes over its trace id: {@code X-Trace-Id} and the Jaeger trace are the same id.
 */
@Component
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
public class TraceFilter extends OncePerRequestFilter {

    public static final String LAB_SESSION_HEADER = "X-Lab-Session";
    public static final String LAB_ID_HEADER = "X-Lab-Id";
    public static final String LAB_SCENARIO_HEADER = "X-Lab-Scenario";
    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String ANONYMOUS_CHANNEL = "anonymous";

    private static final Pattern SAFE_HEADER_VALUE = Pattern.compile("[A-Za-z0-9._:-]{1,64}");

    private final TraceRecorder recorder;
    private final TraceStore store;
    private final TraceProperties properties;
    private final LocaleResolver localeResolver;
    private final ObjectProvider<Tracer> tracer;

    public TraceFilter(
            TraceRecorder recorder,
            TraceStore store,
            TraceProperties properties,
            LocaleResolver localeResolver,
            ObjectProvider<Tracer> tracer) {
        this.recorder = recorder;
        this.store = store;
        this.properties = properties;
        this.localeResolver = localeResolver;
        this.tracer = tracer;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        if (!properties.enabled()) {
            return true;
        }
        String path = request.getRequestURI().substring(request.getContextPath().length());
        boolean included = properties.includedPathPrefixes().stream().anyMatch(path::startsWith);
        if (!included) {
            return true;
        }
        boolean excluded = properties.excludedPathPrefixes().stream().anyMatch(path::startsWith);
        // Lab actions (e.g. POST /laboratories/{id}/reset) are traced even under an excluded prefix.
        boolean labAction = !"GET".equals(request.getMethod()) && request.getHeader(LAB_SESSION_HEADER) != null;
        return excluded && !labAction;
    }

    /**
     * Trace id of the current OpenTelemetry span, or null when tracing is off (the no-op tracer has no span).
     * <p>
     * Only a root span started by this server counts. A span continued from an incoming {@code traceparent} header
     * carries a trace id the caller chose, and the trace store is keyed by trace id: adopting it would let one
     * client overwrite another session's trace. Such requests keep a fresh learning trace id.
     */
    private String currentOpenTelemetryTraceId() {
        Tracer current = tracer.getIfAvailable();
        Span span = current == null ? null : current.currentSpan();
        if (span == null || span.context().parentId() != null) {
            return null;
        }
        return span.context().traceId();
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        TraceContext context = TraceContext.withTraceId(
                currentOpenTelemetryTraceId(),
                safe(request.getHeader(LAB_SESSION_HEADER), ANONYMOUS_CHANNEL),
                safe(request.getHeader(LAB_ID_HEADER), null),
                safe(request.getHeader(LAB_SCENARIO_HEADER), null));
        String path = request.getRequestURI();
        context.setHttpMethod(request.getMethod());
        context.setPath(path);
        context.setLocale(localeResolver.resolveLocale(request));
        TraceContextHolder.set(context);
        MDC.put("traceId", context.getTraceId());
        store.start(
                context.getTraceId(),
                context.getLabSessionId(),
                context.getLaboratoryId(),
                context.getScenarioId(),
                request.getMethod(),
                path);
        response.setHeader(TRACE_ID_HEADER, context.getTraceId());

        recordSimulatedContainerSteps();
        String rootSpan = context.newSpanId();
        recorder.record(TraceRecorder.event(EventType.HTTP_REQUEST, Layer.SERVLET, request.getMethod() + " " + path)
                .spanId(rootSpan)
                .status(TraceStatus.STARTED)
                .className(getClass().getName())
                .methodName("doFilterInternal")
                .inputSummary(describeRequest(request))
                .data(Map.of(
                        "method",
                        request.getMethod(),
                        "path",
                        path,
                        "query",
                        request.getQueryString() == null ? "" : request.getQueryString()))
                .explanation(TraceText.get("servlet.request"))
                .educationalNote(TraceText.get("servlet.filterNote")));
        context.pushSpan(rootSpan);

        long start = System.nanoTime();
        try {
            chain.doFilter(request, response);
        } finally {
            long micros = (System.nanoTime() - start) / 1_000;
            context.popSpan(rootSpan);
            int status = response.getStatus();
            recorder.record(TraceRecorder.event(
                            EventType.HTTP_RESPONSE, Layer.SERVLET, status + " " + request.getMethod() + " " + path)
                    .parentSpanId(rootSpan)
                    .status(status < 400 ? TraceStatus.SUCCESS : TraceStatus.FAILED)
                    .durationMicros(micros)
                    .className(getClass().getName())
                    .methodName("doFilterInternal")
                    .outputSummary(
                            "HTTP " + status + ", " + context.getSqlCount().get() + " SQL statement(s)")
                    .data(Map.of(
                            "status",
                            status,
                            "sqlCount",
                            context.getSqlCount().get(),
                            "contentType",
                            response.getContentType() == null ? "" : response.getContentType()))
                    .explanation(TraceText.get("servlet.response", micros / 1000.0)));
            store.complete(context.getTraceId(), status, micros);
            TraceContextHolder.clear();
            MDC.remove("traceId");
        }
    }

    /**
     * Tomcat's work before the first filter (connector accept, HTTP parsing, worker thread hand-off) cannot be observed
     * from inside the application. These two events explain it and are marked {@link ObservationType#SIMULATED}: only
     * the worker thread name is real.
     */
    private void recordSimulatedContainerSteps() {
        String thread = Thread.currentThread().getName();
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.CONTAINER, "Connector: accept + parse HTTP")
                .status(TraceStatus.INFO)
                .observationType(ObservationType.SIMULATED)
                .className("org.apache.coyote.http11.Http11NioProtocol")
                .data(Map.of("simulated", true, "connector", "NIO (Http11NioProtocol)"))
                .explanation(TraceText.get("container.accept"))
                .educationalNote(TraceText.get("container.acceptNote")));
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.CONTAINER, "Worker thread assigned: " + thread)
                .status(TraceStatus.INFO)
                .observationType(ObservationType.SIMULATED)
                .className("org.apache.tomcat.util.threads.ThreadPoolExecutor")
                .data(Map.of("simulated", true, "workerThread", thread))
                .explanation(TraceText.get("container.worker", thread))
                .educationalNote(TraceText.get("container.workerNote")));
    }

    private static String describeRequest(HttpServletRequest request) {
        // Only a safe allowlist of headers is ever recorded; Authorization/Cookie are never read here.
        Map<String, String> headers = new LinkedHashMap<>();
        for (String name : new String[] {"Content-Type", "Accept", LAB_ID_HEADER, LAB_SCENARIO_HEADER}) {
            String value = request.getHeader(name);
            if (value != null) {
                headers.put(name, value);
            }
        }
        headers.put("Authorization", request.getHeader("Authorization") == null ? "(none)" : "Bearer ***");
        return headers.toString();
    }

    private static String safe(String value, String fallback) {
        return value != null && SAFE_HEADER_VALUE.matcher(value).matches() ? value : fallback;
    }
}
