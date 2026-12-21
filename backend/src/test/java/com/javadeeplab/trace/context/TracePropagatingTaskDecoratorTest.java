package com.javadeeplab.trace.context;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.MDC;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * TE-03 unit tests for {@link TracePropagatingTaskDecorator}: what crosses the thread boundary, and — just as
 * important — what does not stay behind when a pooled thread is reused. Deterministic by construction: a
 * single-thread pool plus latches, so every assertion runs after the worker has provably finished.
 */
class TracePropagatingTaskDecoratorTest {

    private final TracePropagatingTaskDecorator decorator = new TracePropagatingTaskDecorator();

    private ExecutorService pool;

    @AfterEach
    void cleanUp() {
        if (pool != null) {
            pool.shutdownNow();
        }
        // Never let one test's ThreadLocals leak into another test on the JUnit thread.
        TraceContextHolder.clear();
        MDC.clear();
        SecurityContextHolder.clearContext();
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @Timeout(10)
    void propagatesForkedTraceMdcSecurityContextAndLocaleToTheWorker() throws Exception {
        pool = Executors.newSingleThreadExecutor();
        TraceContext context = new TraceContext("session-1", "lab-1", "scenario-1");
        context.setLocale(Locale.of("tr"));
        String submittingSpan = context.newSpanId();
        context.pushSpan(submittingSpan);
        TraceContextHolder.set(context);
        MDC.put("traceId", context.getTraceId());
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("student", "n/a"));
        LocaleContextHolder.setLocale(Locale.of("tr"));

        WorkerObservations seen = runDecorated(() -> {});

        assertThat(seen.trace).isPresent();
        assertThat(seen.trace.orElseThrow().getTraceId()).isEqualTo(context.getTraceId());
        // Parent span frozen at submission time — even though the request thread keeps running.
        assertThat(seen.trace.orElseThrow().currentSpanId()).isEqualTo(submittingSpan);
        assertThat(seen.mdcTraceId).isEqualTo(context.getTraceId());
        assertThat(seen.authentication.getName()).isEqualTo("student");
        assertThat(seen.locale).isEqualTo(Locale.of("tr"));
        assertThat(seen.threadName).isNotEqualTo(Thread.currentThread().getName());
    }

    @Test
    @Timeout(10)
    void pooledThreadReuseLeavesNoContextBehind() throws Exception {
        pool = Executors.newSingleThreadExecutor();

        // First task runs with a full context on the single pooled thread.
        TraceContext context = new TraceContext("session-1", "lab-1", "scenario-1");
        TraceContextHolder.set(context);
        MDC.put("traceId", context.getTraceId());
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("student", "n/a"));
        LocaleContextHolder.setLocale(Locale.of("tr"));
        runDecorated(() -> {});

        // The request is over: TraceFilter has cleared the submitting thread.
        TraceContextHolder.clear();
        MDC.clear();
        SecurityContextHolder.clearContext();
        LocaleContextHolder.resetLocaleContext();

        // Second task on the SAME pooled thread, submitted with no context at all (not decorated).
        WorkerObservations leftover = runBare();

        assertThat(leftover.trace).isEmpty();
        assertThat(leftover.mdcTraceId).isNull();
        assertThat(leftover.authentication).isNull();
        assertThat(leftover.locale).isNotEqualTo(Locale.of("tr"));
    }

    @Test
    @Timeout(10)
    void taskWithoutCapturedContextStillRunsAndClearsAfterwards() throws Exception {
        pool = Executors.newSingleThreadExecutor();

        WorkerObservations seen = runDecorated(() -> MDC.put("traceId", "set-by-the-task"));

        // Nothing was captured, so nothing was set for the task…
        assertThat(seen.trace).isEmpty();
        // …but whatever the task itself set is wiped before the thread returns to the pool.
        WorkerObservations leftover = runBare();
        assertThat(leftover.mdcTraceId).isNull();
        assertThat(leftover.threadName).isEqualTo(seen.threadName);
    }

    /**
     * Runs a decorated task on the pool. Observations are captured <b>inside</b> the decorated task, i.e. after
     * the decorator has set the propagated values on the worker thread.
     */
    private WorkerObservations runDecorated(Runnable body) throws InterruptedException {
        WorkerObservations observations = new WorkerObservations();
        CountDownLatch done = new CountDownLatch(1);
        pool.execute(decorator.decorate(() -> {
            observations.capture();
            body.run();
            done.countDown();
        }));
        assertThat(done.await(5, TimeUnit.SECONDS))
                .as("decorated worker finished")
                .isTrue();
        return observations;
    }

    /** Runs a raw, undecorated task on the same pool to inspect what a previous task left behind. */
    private WorkerObservations runBare() throws InterruptedException {
        WorkerObservations observations = new WorkerObservations();
        CountDownLatch done = new CountDownLatch(1);
        pool.execute(() -> {
            observations.capture();
            done.countDown();
        });
        assertThat(done.await(5, TimeUnit.SECONDS)).as("bare worker finished").isTrue();
        return observations;
    }

    private static final class WorkerObservations {
        Optional<TraceContext> trace;
        String mdcTraceId;
        Authentication authentication;
        Locale locale;
        String threadName;

        void capture() {
            trace = TraceContextHolder.current();
            mdcTraceId = MDC.get("traceId");
            authentication = SecurityContextHolder.getContext().getAuthentication();
            locale = LocaleContextHolder.getLocale();
            threadName = Thread.currentThread().getName();
        }
    }
}
