package com.javadeeplab.background.scheduling.service.impl;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.FixedRateTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.scheduling.config.Task;
import org.springframework.scheduling.config.TaskManagementConfigUtils;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.PeriodicTrigger;
import org.springframework.scheduling.support.SimpleTriggerContext;
import org.springframework.stereotype.Component;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Calculation;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Matrix;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Row;
import com.javadeeplab.background.scheduling.model.SchedulingExperiment;
import com.javadeeplab.trace.service.TraceText;

@Component
class SchedulingExperimentRunner {
    private static final Map<String, Class<? extends Task>> EXPECTED_TASKS = Map.of(
            "TraceStore.evictExpired", FixedDelayTask.class,
            "TraceStreamService.heartbeat", FixedDelayTask.class,
            "StepperServiceImpl.expireIdleRuns", FixedDelayTask.class);
    private static final Instant PERIODIC_START = Instant.parse("2026-01-01T00:00:00Z");
    private static final long WAIT_MS = 2_000;
    private static final long LOCK_NAMESPACE = 0x5301_0000_0000_0000L;

    private final ScheduledTaskHolder taskHolder;
    private final DataSource dataSource;
    // Guard pair acquisition so concurrent experiments cannot each borrow one connection and stall.
    private final Semaphore connectionPair = new Semaphore(1);

    SchedulingExperimentRunner(
            @Qualifier(TaskManagementConfigUtils.SCHEDULED_ANNOTATION_PROCESSOR_BEAN_NAME) ScheduledTaskHolder taskHolder,
            DataSource dataSource) {
        this.taskHolder = taskHolder;
        this.dataSource = dataSource;
    }

    SchedulingLabResult run(SchedulingExperiment experiment) {
        try {
            return switch (experiment) {
                case REGISTRY -> registry();
                case CRON -> cron();
                case RATE_VS_DELAY -> rateVsDelay();
                case THREAD_POOL -> threadPool();
                case FAILURE -> failure();
                case SINGLE_RUNNER -> singleRunner();
            };
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Scheduling experiment interrupted", ex);
        } catch (SQLException | ExecutionException | TimeoutException ex) {
            throw new IllegalStateException("Scheduling experiment failed", ex);
        }
    }

    private SchedulingLabResult registry() {
        var tasks = taskHolder.getScheduledTasks().stream()
                .map(scheduled -> scheduled.getTask())
                .map(task -> Map.entry(simpleMethodName(task), task))
                .sorted(Comparator.comparing(Map.Entry::getKey))
                .toList();
        var rows = tasks.stream()
                .map(entry -> new Row(
                        entry.getKey(),
                        List.of(
                                entry.getValue() instanceof FixedDelayTask,
                                entry.getValue() instanceof FixedRateTask,
                                entry.getValue() instanceof CronTask)))
                .toList();
        var checks = EXPECTED_TASKS.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .map(expected -> {
                    String actual = tasks.stream()
                            .filter(task -> task.getKey().equals(expected.getKey()))
                            .map(task -> task.getValue().getClass().getSimpleName())
                            .findFirst()
                            .orElseGet(() -> label("missing"));
                    return check(expected.getKey(), actual, expected.getValue().getSimpleName());
                })
                .toList();
        return result(
                SchedulingExperiment.REGISTRY, "task", List.of("fixed-delay", "fixed-rate", "cron"), rows, checks);
    }

    private static String simpleMethodName(Task task) {
        // Spring wraps scheduled methods to track their outcome and delegates their names through toString().
        String name = task.toString();
        int methodSeparator = name.lastIndexOf('.');
        int classSeparator =
                Math.max(name.lastIndexOf('.', methodSeparator - 1), name.lastIndexOf('$', methodSeparator - 1));
        return name.substring(classSeparator + 1);
    }

    private static SchedulingLabResult cron() {
        var checks = new ArrayList<Calculation>();
        cronRuns(checks, "weekday", "0 0 9 * * MON-FRI", "2026-03-27T09:00Z", "2026-03-30T09:00Z", "2026-03-31T09:00Z");
        String daily = "0 30 2 * * *";
        cronRuns(
                checks,
                "spring-berlin",
                daily,
                "2026-03-28T03:00+01:00[Europe/Berlin]",
                "2026-03-30T02:30+02:00[Europe/Berlin]",
                "2026-03-31T02:30+02:00[Europe/Berlin]");
        cronRuns(
                checks,
                "autumn-berlin",
                daily,
                "2026-10-24T03:00+02:00[Europe/Berlin]",
                "2026-10-25T02:30+02:00[Europe/Berlin]",
                "2026-10-25T02:30+01:00[Europe/Berlin]",
                "2026-10-26T02:30+01:00[Europe/Berlin]");
        cronRuns(checks, "spring-utc", daily, "2026-03-28T03:00Z", "2026-03-29T02:30Z", "2026-03-30T02:30Z");
        cronRuns(checks, "autumn-utc", daily, "2026-10-24T03:00Z", "2026-10-25T02:30Z", "2026-10-26T02:30Z");
        var rows = checks.stream()
                .map(check -> new Row(check.expression() + " · " + check.value(), List.of(check.exact())))
                .toList();
        return result(SchedulingExperiment.CRON, "run", List.of("as-expected"), rows, checks);
    }

    private static void cronRuns(
            List<Calculation> checks, String group, String expression, String start, String... expected) {
        CronExpression cron = CronExpression.parse(expression);
        ZonedDateTime next = ZonedDateTime.parse(start);
        for (int i = 0; i < expected.length; i++) {
            next = cron.next(next);
            checks.add(check(TraceText.get("sch01.cron." + group, i + 1), next, expected[i]));
        }
    }

    private static SchedulingLabResult rateVsDelay() {
        var rate = periodicRuns(true, 2, 4, 6);
        var delay = periodicRuns(false, 5, 10, 15);
        var rows = new ArrayList<Row>();
        var checks = new ArrayList<Calculation>();
        for (int i = 0; i < rate.size(); i++) {
            var rateRun = rate.get(i);
            var delayRun = delay.get(i);
            rows.add(new Row(
                    TraceText.get("sch01.periodic.row", i + 1, rateRun.value(), delayRun.value()),
                    List.of(rateRun.exact(), delayRun.exact())));
            checks.add(rateRun);
            checks.add(delayRun);
        }
        return result(
                SchedulingExperiment.RATE_VS_DELAY, "run-seconds", List.of("fixed-rate", "fixed-delay"), rows, checks);
    }

    private static List<Calculation> periodicRuns(boolean fixedRate, long... expected) {
        var trigger = new PeriodicTrigger(Duration.ofSeconds(2));
        trigger.setFixedRate(fixedRate);
        Instant start = PERIODIC_START;
        var context = new SimpleTriggerContext(Clock.fixed(start, ZoneOffset.UTC));
        var checks = new ArrayList<Calculation>();
        Instant completion = start;
        for (int i = 0; i < expected.length; i++) {
            Instant scheduled = trigger.nextExecution(context);
            Instant actual = scheduled.isAfter(completion) ? scheduled : completion;
            completion = actual.plusSeconds(3);
            context.update(scheduled, actual, completion);
            long nextSeconds =
                    Duration.between(start, trigger.nextExecution(context)).toSeconds();
            String kind = fixedRate ? "fixed-rate" : "fixed-delay";
            checks.add(check(TraceText.get("sch01.periodic.next", label(kind), i + 1), nextSeconds, expected[i]));
        }
        return checks;
    }

    private static SchedulingLabResult threadPool() throws InterruptedException, ExecutionException, TimeoutException {
        var checks = new ArrayList<Calculation>();
        var rows = new ArrayList<Row>();
        for (int size = 1; size <= 2; size++) {
            var probe = probePool(size);
            String pool = TraceText.get("sch01.pool.size", size);
            rows.add(new Row(pool, List.of(probe.started(), probe.queued())));
            checks.add(check(TraceText.get("sch01.pool.started", pool), probe.started(), size == 2));
            checks.add(check(TraceText.get("sch01.pool.queued", pool), probe.queued(), size == 1));
        }
        return result(SchedulingExperiment.THREAD_POOL, "pool", List.of("b-started", "b-queued"), rows, checks);
    }

    private static PoolObservation probePool(int size)
            throws InterruptedException, ExecutionException, TimeoutException {
        var aStarted = new CountDownLatch(1);
        var releaseA = new CountDownLatch(1);
        var bStarted = new CountDownLatch(1);
        try (var workers = new LabThreads()) {
            var scheduler = scheduler(size, workers);
            try {
                Future<?> a = scheduler.submit(() -> {
                    aStarted.countDown();
                    if (!releaseA.await(2 * WAIT_MS, TimeUnit.MILLISECONDS)) {
                        throw new TimeoutException("Job A timed out");
                    }
                    return null;
                });
                await(aStarted);
                Future<?> b = scheduler.schedule(bStarted::countDown, Instant.now());
                if (size == 2) {
                    await(bStarted);
                }
                var observation = new PoolObservation(
                        bStarted.getCount() == 0,
                        scheduler.getScheduledThreadPoolExecutor().getQueue().contains(b));
                releaseA.countDown();
                a.get(WAIT_MS, TimeUnit.MILLISECONDS);
                b.get(WAIT_MS, TimeUnit.MILLISECONDS);
                return observation;
            } finally {
                releaseA.countDown();
                scheduler.shutdown();
            }
        }
    }

    private static SchedulingLabResult failure() throws InterruptedException, ExecutionException, TimeoutException {
        int springRuns;
        try (var workers = new LabThreads()) {
            var scheduler = scheduler(1, workers);
            var reached = new CountDownLatch(1);
            var runs = new AtomicInteger();
            try {
                scheduler.setErrorHandler(error -> {
                    if (!(error instanceof FirstRunFailure)) {
                        throw new IllegalStateException(error);
                    }
                });
                Future<?> repeating = scheduler.scheduleWithFixedDelay(
                        () -> {
                            if (runs.incrementAndGet() == 1) {
                                throw new FirstRunFailure();
                            }
                            reached.countDown();
                        },
                        Duration.ofMillis(10));
                await(reached);
                repeating.cancel(false);
                springRuns = runs.get();
            } finally {
                scheduler.shutdown();
            }
        }

        int jdkRuns;
        boolean exceptional;
        try (var workers = new LabThreads()) {
            var executor = Executors.newSingleThreadScheduledExecutor(workers);
            var runs = new AtomicInteger();
            try {
                Future<?> repeating = executor.scheduleWithFixedDelay(
                        () -> {
                            if (runs.incrementAndGet() == 1) {
                                throw new FirstRunFailure();
                            }
                        },
                        0,
                        10,
                        TimeUnit.MILLISECONDS);
                try {
                    repeating.get(WAIT_MS, TimeUnit.MILLISECONDS);
                    exceptional = false;
                } catch (ExecutionException ex) {
                    exceptional = ex.getCause() instanceof FirstRunFailure;
                }
                jdkRuns = runs.get();
            } finally {
                executor.shutdownNow();
            }
        }

        boolean springContinued = springRuns >= 2;
        boolean jdkContinued = jdkRuns >= 2;
        var rows = List.of(
                new Row("ThreadPoolTaskScheduler", List.of(springContinued)),
                new Row("ScheduledExecutorService", List.of(jdkContinued)));
        return result(
                SchedulingExperiment.FAILURE,
                "scheduler",
                List.of("ran-again"),
                rows,
                List.of(
                        check(label("spring-continued"), springContinued, true),
                        check(label("jdk-continued"), jdkContinued, false),
                        check(label("jdk-runs"), jdkRuns, 1),
                        check(label("jdk-exceptional"), exceptional, true)));
    }

    private SchedulingLabResult singleRunner() throws SQLException, InterruptedException, TimeoutException {
        long requestKey = LOCK_NAMESPACE | (UUID.randomUUID().getLeastSignificantBits() & 0x0000_FFFF_FFFF_FFFFL);
        if (!connectionPair.tryAcquire(WAIT_MS, TimeUnit.MILLISECONDS)) {
            throw new TimeoutException("Timed out waiting for advisory lock experiment connections");
        }
        var runs = new AtomicInteger();
        int initialRuns;
        boolean aAcquired;
        boolean bWhileHeld;
        boolean bAfterCommit;
        try (Connection a = dataSource.getConnection();
                Connection b = dataSource.getConnection()) {
            a.setAutoCommit(false);
            try {
                b.setAutoCommit(false);
                try {
                    aAcquired = runWithAdvisoryLock(a, requestKey, runs::incrementAndGet);
                    bWhileHeld = runWithAdvisoryLock(b, requestKey, runs::incrementAndGet);
                    initialRuns = runs.get();
                    b.rollback();
                    a.commit();
                    bAfterCommit = runWithAdvisoryLock(b, requestKey, runs::incrementAndGet);
                } finally {
                    b.rollback();
                }
            } finally {
                a.rollback();
            }
        } finally {
            connectionPair.release();
        }

        var checks = List.of(
                check(label("a-acquired"), aAcquired, true),
                check(label("b-while-held"), bWhileHeld, false),
                check(label("b-after-commit"), bAfterCommit, true),
                check(label("initial-runs"), initialRuns, 1));
        var rows = List.of(
                new Row(label("a-acquired"), List.of(aAcquired)),
                new Row(label("b-while-held"), List.of(bWhileHeld)),
                new Row(label("b-after-commit"), List.of(bAfterCommit)));
        return result(SchedulingExperiment.SINGLE_RUNNER, "attempt", List.of("acquired"), rows, checks);
    }

    private static boolean runWithAdvisoryLock(Connection connection, long requestKey, Runnable job)
            throws SQLException {
        try (var statement = connection.prepareStatement("SELECT pg_try_advisory_xact_lock(?)")) {
            statement.setQueryTimeout(1);
            statement.setLong(1, requestKey);
            try (var rows = statement.executeQuery()) {
                rows.next();
                boolean acquired = rows.getBoolean(1);
                if (acquired) {
                    job.run();
                }
                return acquired;
            }
        }
    }

    private static ThreadPoolTaskScheduler scheduler(int size, ThreadFactory threadFactory) {
        var scheduler = new ThreadPoolTaskScheduler();
        scheduler.setPoolSize(size);
        scheduler.setThreadFactory(threadFactory);
        scheduler.initialize();
        return scheduler;
    }

    private static void await(CountDownLatch latch) throws InterruptedException, TimeoutException {
        if (!latch.await(WAIT_MS, TimeUnit.MILLISECONDS)) {
            throw new TimeoutException("Timed out waiting for a scheduling job");
        }
    }

    private static SchedulingLabResult result(
            SchedulingExperiment experiment,
            String header,
            List<String> columns,
            List<Row> rows,
            List<Calculation> checks) {
        var matrix = new Matrix(
                TraceText.get("sch01.matrix.title." + experiment.slug()),
                label(header),
                columns.stream().map(SchedulingExperimentRunner::label).toList(),
                List.copyOf(rows));
        return new SchedulingLabResult(experiment.slug(), matrix, List.copyOf(checks));
    }

    private static String label(String key) {
        return TraceText.get("sch01.label." + key);
    }

    private static Calculation check(String expression, Object observed, Object expected) {
        String type = expected instanceof Boolean ? "boolean" : expected instanceof Number ? "integer" : "string";
        String value = String.valueOf(observed);
        String target = String.valueOf(expected);
        return new Calculation(expression, type, value, target, value.equals(target));
    }

    private record PoolObservation(boolean started, boolean queued) {}

    private static final class FirstRunFailure extends RuntimeException {}

    private static final class LabThreads implements ThreadFactory, AutoCloseable {
        private final ThreadFactory factory =
                Thread.ofPlatform().name("sch01-lab-", 0).factory();
        private final List<Thread> threads = new CopyOnWriteArrayList<>();

        @Override
        public Thread newThread(Runnable task) {
            Thread thread = factory.newThread(task);
            threads.add(thread);
            return thread;
        }

        @Override
        public void close() throws InterruptedException, TimeoutException {
            for (Thread thread : threads) {
                if (!thread.join(Duration.ofMillis(WAIT_MS))) {
                    throw new TimeoutException("Scheduling worker did not stop");
                }
            }
        }
    }
}
