package com.javadeeplab.trace.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.context.TracePropagatingTaskDecorator;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceSanitizer;
import com.javadeeplab.trace.service.TraceStore;
import com.javadeeplab.trace.service.TraceStreamService;

import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

/**
 * TE-03 acceptance: an {@code @Async} call's events land under the same trace, parented to the span that was
 * active when the task was submitted, and the pooled thread is clean afterwards. Runs against Spring Boot's
 * auto-configured {@code applicationTaskExecutor} — once as a platform-thread pool, once with virtual threads —
 * with the real trace engine (recorder, in-memory store, sanitizer, stream) wired by hand.
 */
class AsyncTracePropagationTest {

    private final ApplicationContextRunner platformRunner = baseRunner()
            .withPropertyValues(
                    "spring.task.execution.pool.core-size=1",
                    "spring.task.execution.pool.max-size=1",
                    "spring.task.execution.pool.queue-capacity=10");

    private final ApplicationContextRunner virtualThreadRunner =
            baseRunner().withPropertyValues("spring.threads.virtual.enabled=true");

    private ApplicationContextRunner baseRunner() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(TaskExecutionAutoConfiguration.class))
                .withUserConfiguration(AsyncConfig.class, TraceEngineConfig.class);
    }

    @Test
    @Timeout(30)
    void bootAppliesOurDecoratorToTheAutoConfiguredExecutor() {
        platformRunner.run(context -> {
            assertThat(context).hasSingleBean(TaskDecorator.class);
            assertThat(context.getBean(TaskDecorator.class)).isInstanceOf(TracePropagatingTaskDecorator.class);
        });
    }

    @Test
    @Timeout(30)
    void asyncMethodEventsAppearUnderTheRequestTrace() {
        platformRunner.run(context -> {
            TraceStore store = context.getBean(TraceStore.class);
            TraceRecorder recorder = context.getBean(TraceRecorder.class);
            AsyncProbe probe = context.getBean(AsyncProbe.class);
            Recorded recorded = driveAsyncCall(store, recorder, probe);

            assertThat(recorded.asyncEnter.traceId()).isEqualTo(recorded.requestContext.getTraceId());
            // The @Async method becomes a child of the span that submitted it.
            assertThat(recorded.asyncEnter.parentSpanId()).isEqualTo(recorded.submittingSpan);
            assertThat(recorded.asyncEnter.spanId()).isNotEqualTo(recorded.submittingSpan);
            // Its events come from the worker thread, not the request thread.
            assertThat(recorded.asyncEnter.threadName())
                    .isNotEqualTo(Thread.currentThread().getName());
            assertThat(recorded.asyncExit.parentSpanId()).isEqualTo(recorded.asyncEnter.spanId());
            // Ordering stays unique across both threads (shared atomic counter).
            assertThat(store.events(recorded.requestContext.getTraceId()).orElseThrow())
                    .extracting(TraceEvent::sequence)
                    .doesNotHaveDuplicates();
        });
    }

    @Test
    @Timeout(30)
    void pooledExecutorThreadCarriesNothingAfterTheAsyncTask() throws Exception {
        platformRunner.run(context -> {
            TraceStore store = context.getBean(TraceStore.class);
            TraceRecorder recorder = context.getBean(TraceRecorder.class);
            AsyncProbe probe = context.getBean(AsyncProbe.class);
            try {
                driveAsyncCall(store, recorder, probe);
            } finally {
                // The request is over, as it would be after TraceFilter's finally block.
                TraceContextHolder.clear();
                MDC.clear();
                SecurityContextHolder.clearContext();
            }

            // The next task through the same single-thread executor must start clean.
            ThreadPoolTaskExecutor executor = context.getBean(
                    TaskExecutionAutoConfiguration.APPLICATION_TASK_EXECUTOR_BEAN_NAME, ThreadPoolTaskExecutor.class);
            CountDownLatch done = new CountDownLatch(1);
            AtomicReference<String> leftoverTraceId = new AtomicReference<>("unset");
            AtomicReference<String> leftoverMdc = new AtomicReference<>("unset");
            AtomicReference<String> leftoverAuthentication = new AtomicReference<>("unset");
            executor.execute(() -> {
                leftoverTraceId.set(
                        TraceContextHolder.current().map(c -> c.getTraceId()).orElse(null));
                leftoverMdc.set(MDC.get("traceId"));
                leftoverAuthentication.set(
                        SecurityContextHolder.getContext().getAuthentication() == null
                                ? null
                                : SecurityContextHolder.getContext()
                                        .getAuthentication()
                                        .getName());
                done.countDown();
            });
            assertThat(done.await(5, TimeUnit.SECONDS)).as("second task ran").isTrue();
            assertThat(leftoverTraceId.get()).isNull();
            assertThat(leftoverMdc.get()).isNull();
            assertThat(leftoverAuthentication.get()).isNull();
        });
    }

    @Test
    @Timeout(30)
    void virtualThreadExecutorPropagatesTheSameWay() {
        virtualThreadRunner.run(context -> {
            TraceStore store = context.getBean(TraceStore.class);
            TraceRecorder recorder = context.getBean(TraceRecorder.class);
            AsyncProbe probe = context.getBean(AsyncProbe.class);
            Recorded recorded = driveAsyncCall(store, recorder, probe);

            assertThat(recorded.asyncEnter.traceId()).isEqualTo(recorded.requestContext.getTraceId());
            assertThat(recorded.asyncEnter.parentSpanId()).isEqualTo(recorded.submittingSpan);
            assertThat(recorded.asyncEnter.threadName())
                    .isNotEqualTo(Thread.currentThread().getName());
        });
    }

    /**
     * Simulates one traced request that submits an {@code @Async} method: a TraceContext with a submitting span
     * (what LayerTracingAspect would have pushed), a request-thread event, MDC and an authenticated security
     * context.
     */
    private Recorded driveAsyncCall(TraceStore store, TraceRecorder recorder, AsyncProbe probe) {
        TraceContext requestContext = new TraceContext("session-1", "product-crud", "scenario-1");
        TraceContextHolder.set(requestContext);
        store.start(requestContext.getTraceId(), "session-1", "product-crud", "scenario-1", "POST", "/api/v1/products");
        MDC.put("traceId", requestContext.getTraceId());
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("student", "n/a"));
        try {
            String submittingSpan = requestContext.newSpanId();
            requestContext.pushSpan(submittingSpan);
            recorder.record(TraceRecorder.event(EventType.METHOD_ENTER, Layer.SERVICE, "TestController.submit()")
                    .spanId(submittingSpan)
                    .status(TraceStatus.STARTED)
                    .className("TestController")
                    .methodName("submit"));

            probe.tracedWork().join();

            List<TraceEvent> events = store.events(requestContext.getTraceId()).orElseThrow();
            TraceEvent asyncEnter = events.stream()
                    .filter(e -> e.methodName().equals("tracedWork") && e.eventType() == EventType.METHOD_ENTER)
                    .findFirst()
                    .orElseThrow();
            TraceEvent asyncExit = events.stream()
                    .filter(e -> e.methodName().equals("tracedWork") && e.eventType() == EventType.METHOD_EXIT)
                    .findFirst()
                    .orElseThrow();
            return new Recorded(requestContext, submittingSpan, asyncEnter, asyncExit);
        } finally {
            TraceContextHolder.clear();
            MDC.clear();
            SecurityContextHolder.clearContext();
        }
    }

    private record Recorded(
            TraceContext requestContext, String submittingSpan, TraceEvent asyncEnter, TraceEvent asyncExit) {}

    /** Mirrors what a service does under LayerTracingAspect: one span per method, enter and exit events. */
    static class AsyncProbe {

        private final TraceRecorder recorder;

        AsyncProbe(TraceRecorder recorder) {
            this.recorder = recorder;
        }

        @Async
        public CompletableFuture<Void> tracedWork() {
            TraceContext context = TraceContextHolder.current().orElseThrow();
            String spanId = context.newSpanId();
            recorder.record(TraceRecorder.event(EventType.METHOD_ENTER, Layer.SERVICE, "AsyncProbe.tracedWork()")
                    .spanId(spanId)
                    .status(TraceStatus.STARTED)
                    .className(AsyncProbe.class.getName())
                    .methodName("tracedWork"));
            context.pushSpan(spanId);
            recorder.record(TraceRecorder.event(EventType.METHOD_EXIT, Layer.SERVICE, "AsyncProbe.tracedWork() done")
                    .parentSpanId(spanId)
                    .status(TraceStatus.SUCCESS)
                    .className(AsyncProbe.class.getName())
                    .methodName("tracedWork"));
            context.popSpan(spanId);
            return CompletableFuture.completedFuture(null);
        }
    }

    /** The real trace engine, hand-wired: no application context beyond the executor under test. */
    @Configuration(proxyBeanMethods = false)
    static class TraceEngineConfig {

        @Bean
        TraceProperties traceProperties() {
            return new TraceProperties(
                    true,
                    300,
                    1000,
                    Duration.ofMinutes(30),
                    2000,
                    10000,
                    Duration.ofMinutes(30),
                    2000,
                    List.of("/api/"),
                    List.of());
        }

        @Bean
        ObjectMapper objectMapper() {
            return JsonMapper.builder().build();
        }

        @Bean
        TraceSanitizer traceSanitizer(ObjectMapper objectMapper, TraceProperties properties) {
            return new TraceSanitizer(objectMapper, properties);
        }

        @Bean
        TraceStore traceStore(TraceProperties properties) {
            return new TraceStore(properties);
        }

        @Bean
        TraceStreamService traceStreamService(TraceProperties properties) {
            return new TraceStreamService(properties);
        }

        @Bean
        TraceRecorder traceRecorder(
                TraceStore store, TraceStreamService stream, TraceSanitizer sanitizer, TraceProperties properties) {
            return new TraceRecorder(store, stream, sanitizer, properties);
        }

        @Bean
        AsyncProbe asyncProbe(TraceRecorder recorder) {
            return new AsyncProbe(recorder);
        }
    }
}
