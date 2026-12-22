package com.javadeeplab.stepper.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import com.javadeeplab.stepper.config.StepperProperties;
import com.javadeeplab.stepper.exception.StepperException;
import com.javadeeplab.stepper.exception.StepperException.StepperError;
import com.javadeeplab.stepper.model.RunSnapshot;
import com.javadeeplab.stepper.scenario.LostUpdateScenario;
import com.javadeeplab.stepper.scenario.SteppedScenario;

class StepperServiceImplTest {

    private static final Duration IDLE_TIMEOUT = Duration.ofMinutes(2);

    private final MutableClock clock = new MutableClock(Instant.parse("2026-12-22T10:00:00Z"));
    private final List<String> expired = new ArrayList<>();
    private final GatedScenario gated = new GatedScenario();
    private final StepperServiceImpl service =
            new StepperServiceImpl(List.of(new LostUpdateScenario(), gated), properties(Duration.ofSeconds(2)), clock);

    @AfterEach
    void stopRuns() {
        service.stopAll();
    }

    @Test
    void interleavedStepsLoseAnUpdate() {
        RunSnapshot started = start("conn-a");
        assertThat(started.threads()).allSatisfy(thread -> {
            assertThat(thread.nextStep()).isEqualTo("read");
            assertThat(thread.jvmState()).isEqualTo("WAITING");
        });

        String run = started.runId();
        service.step("conn-a", run, "A");
        RunSnapshot bothRead = service.step("conn-a", run, "B");
        assertThat(bothRead.threads())
                .allSatisfy(thread -> assertThat(thread.local()).containsEntry("local", 0));
        service.step("conn-a", run, "A");
        RunSnapshot aWrote = service.step("conn-a", run, "A");
        assertThat(aWrote.shared()).containsEntry("counter", 1);
        assertThat(aWrote.threads().getFirst().finished()).isTrue();
        assertThat(aWrote.threads().getFirst().jvmState()).isEqualTo("TERMINATED");
        service.step("conn-a", run, "B");
        RunSnapshot done = service.step("conn-a", run, "B");

        assertThat(done.finished()).isTrue();
        assertThat(done.verdict()).isEqualTo(LostUpdateScenario.LOST_UPDATE);
        assertThat(done.shared()).containsEntry("counter", 1).containsEntry("expected", 2);
        assertThat(done.history())
                .containsExactly("A:read", "B:read", "A:increment", "A:write", "B:increment", "B:write");
        assertThat(service.activeRuns()).as("a finished run is released").isZero();
    }

    @Test
    void oneThreadAfterTheOtherKeepsBothUpdates() {
        String run = start("conn-a").runId();
        for (String thread : List.of("A", "A", "A", "B", "B")) {
            service.step("conn-a", run, thread);
        }
        RunSnapshot done = service.step("conn-a", run, "B");

        assertThat(done.verdict()).isEqualTo(LostUpdateScenario.CORRECT);
        assertThat(done.shared()).containsEntry("counter", 2);
    }

    @Test
    void anotherConnectionCannotControlTheRun() {
        String run = start("conn-a").runId();

        assertError(() -> service.step("conn-b", run, "A"), StepperError.RUN_NOT_FOUND);
        assertError(() -> service.cancel("conn-b", run), StepperError.RUN_NOT_FOUND);
        assertThat(service.disconnect("conn-b")).isZero();
        // A foreign run and a run that does not exist look the same, so ids cannot be probed.
        assertError(() -> service.step("conn-b", "no-such-run", "A"), StepperError.RUN_NOT_FOUND);

        RunSnapshot owner = service.step("conn-a", run, "A");
        assertThat(owner.history()).as("the foreign commands changed nothing").containsExactly("A:read");
        assertThat(service.activeRuns()).isOne();
    }

    @Test
    void abandonedRunIsCleanedUpAfterTheIdleTimeout() {
        String run = start("conn-a").runId();

        clock.advance(IDLE_TIMEOUT.minusSeconds(1));
        assertThat(service.expireIdleRuns()).isZero();
        service.step("conn-a", run, "A");
        clock.advance(IDLE_TIMEOUT.minusSeconds(1));
        assertThat(service.expireIdleRuns()).as("a step counts as activity").isZero();

        clock.advance(Duration.ofSeconds(2));
        assertThat(service.expireIdleRuns()).isOne();

        assertThat(expired).containsExactly(run);
        assertThat(service.activeRuns()).isZero();
        assertThat(liveWorkers(run)).as("the run's threads are stopped").isEmpty();
        assertError(() -> service.step("conn-a", run, "A"), StepperError.RUN_NOT_FOUND);
    }

    @Test
    void closingTheConnectionStopsOnlyItsRuns() {
        String first = start("conn-a").runId();
        String second = start("conn-a").runId();
        String other = start("conn-b").runId();

        assertThat(service.disconnect("conn-a")).isEqualTo(2);

        assertThat(service.activeRuns()).isOne();
        assertThat(liveWorkers(first)).isEmpty();
        assertThat(liveWorkers(second)).isEmpty();
        assertThat(service.step("conn-b", other, "A").history()).containsExactly("A:read");
    }

    @Test
    void cancelStopsTheRun() {
        String run = start("conn-a").runId();

        service.cancel("conn-a", run);

        assertThat(service.activeRuns()).isZero();
        assertThat(liveWorkers(run)).isEmpty();
        assertThat(expired).as("cancel is not an expiry").isEmpty();
    }

    @Test
    void limitsCapRunsPerConnectionAndOnTheServer() {
        start("conn-a");
        start("conn-a");
        start("conn-a");
        assertError(() -> start("conn-a"), StepperError.RUN_LIMIT);

        start("conn-b");
        start("conn-b");
        assertError(() -> start("conn-c"), StepperError.CAPACITY);
    }

    @Test
    void invalidStepsAreRejected() {
        assertError(() -> service.start("conn-a", "no-such-scenario", expired::add), StepperError.UNKNOWN_SCENARIO);

        String run = start("conn-a").runId();
        assertError(() -> service.step("conn-a", run, "Z"), StepperError.UNKNOWN_THREAD);
        for (int i = 0; i < 3; i++) {
            service.step("conn-a", run, "A");
        }
        assertError(() -> service.step("conn-a", run, "A"), StepperError.THREAD_FINISHED);
    }

    @Test
    void startsAreRateLimitedPerConnection() {
        for (int i = 0; i < 6; i++) {
            service.cancel("conn-a", start("conn-a").runId());
        }
        assertError(() -> start("conn-a"), StepperError.RATE_LIMITED);
        assertThat(start("conn-b").runId())
                .as("other connections are not affected")
                .isNotBlank();

        clock.advance(Duration.ofMinutes(1));
        assertThat(start("conn-a").runId()).as("the window slides").isNotBlank();
    }

    @Test
    void startWithoutAScenarioIsRejectedNotCrashed() {
        assertError(() -> service.start("conn-a", null, expired::add), StepperError.UNKNOWN_SCENARIO);
    }

    @Test
    void aStepThatTimesOutStopsTheRunForGood() {
        StepperServiceImpl strict = new StepperServiceImpl(List.of(gated), properties(Duration.ofMillis(200)), clock);
        try {
            String run = strict.start("conn-a", GatedScenario.ID, expired::add).runId();

            assertError(() -> strict.step("conn-a", run, "T"), StepperError.STEP_TIMEOUT);

            assertThat(strict.activeRuns()).isZero();
            assertThat(liveWorkers(run)).as("the stuck thread is interrupted").isEmpty();
            assertError(() -> strict.step("conn-a", run, "T"), StepperError.RUN_NOT_FOUND);
        } finally {
            strict.stopAll();
        }
    }

    @Test
    void expiryWaitsForAStepInProgressAndKeepsTheRefreshedRun() throws Exception {
        String run = service.start("conn-a", GatedScenario.ID, expired::add).runId();
        clock.advance(IDLE_TIMEOUT.plusSeconds(1));
        CompletableFuture<RunSnapshot> step = CompletableFuture.supplyAsync(() -> service.step("conn-a", run, "T"));
        assertThat(gated.entered.await(5, TimeUnit.SECONDS)).isTrue();

        AtomicReference<Thread> sweeper = new AtomicReference<>();
        CompletableFuture<Integer> sweep = CompletableFuture.supplyAsync(() -> {
            sweeper.set(Thread.currentThread());
            return service.expireIdleRuns();
        });
        awaitBlocked(sweeper);
        gated.proceed.countDown();

        assertThat(step.get(5, TimeUnit.SECONDS).history()).containsExactly("T:work");
        assertThat(sweep.get(5, TimeUnit.SECONDS))
                .as("the step refreshed the run")
                .isZero();
        assertThat(expired).isEmpty();
        assertThat(service.activeRuns()).isOne();
    }

    private static void awaitBlocked(AtomicReference<Thread> thread) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            Thread current = thread.get();
            if (current != null && current.getState() == Thread.State.WAITING) {
                return;
            }
            Thread.sleep(5);
        }
        throw new AssertionError("expiry did not wait for the step lock");
    }

    private static StepperProperties properties(Duration stepTimeout) {
        return new StepperProperties(IDLE_TIMEOUT, Duration.ofSeconds(15), stepTimeout, 3, 5, 6, 4096);
    }

    private RunSnapshot start(String connectionId) {
        return service.start(connectionId, LostUpdateScenario.ID, expired::add);
    }

    private static void assertError(Runnable command, StepperError error) {
        assertThatThrownBy(command::run)
                .isInstanceOf(StepperException.class)
                .extracting(e -> ((StepperException) e).getError())
                .isEqualTo(error);
    }

    private static List<Thread> liveWorkers(String runId) {
        String prefix = "lab-step-" + runId.substring(0, 8);
        return Thread.getAllStackTraces().keySet().stream()
                .filter(thread -> thread.getName().startsWith(prefix) && thread.isAlive())
                .toList();
    }

    private static final class MutableClock extends Clock {

        private volatile Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    /** One thread whose single step blocks until the test lets it go. */
    private static final class GatedScenario implements SteppedScenario {

        static final String ID = "gated";

        final CountDownLatch entered = new CountDownLatch(1);
        final CountDownLatch proceed = new CountDownLatch(1);

        @Override
        public String id() {
            return ID;
        }

        @Override
        public List<String> threadNames() {
            return List.of("T");
        }

        @Override
        public Instance newInstance() {
            return new Instance() {
                @Override
                public void run(String threadName, com.javadeeplab.stepper.scenario.Checkpoint checkpoint)
                        throws InterruptedException {
                    checkpoint.reach("work");
                    entered.countDown();
                    proceed.await();
                    checkpoint.reach("done");
                }

                @Override
                public Map<String, Object> sharedState() {
                    return Map.of();
                }

                @Override
                public Map<String, Object> localState(String threadName) {
                    return Map.of();
                }

                @Override
                public String verdict() {
                    return "DONE";
                }
            };
        }
    }
}
