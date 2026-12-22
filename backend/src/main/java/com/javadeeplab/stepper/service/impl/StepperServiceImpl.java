package com.javadeeplab.stepper.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.javadeeplab.stepper.config.StepperProperties;
import com.javadeeplab.stepper.engine.SteppedRun;
import com.javadeeplab.stepper.exception.StepperException;
import com.javadeeplab.stepper.exception.StepperException.StepperError;
import com.javadeeplab.stepper.model.RunSnapshot;
import com.javadeeplab.stepper.scenario.SteppedScenario;
import com.javadeeplab.stepper.service.StepperService;

import jakarta.annotation.PreDestroy;

@Service
public class StepperServiceImpl implements StepperService {

    private static final Logger log = LoggerFactory.getLogger(StepperServiceImpl.class);
    private static final Duration START_RATE_WINDOW = Duration.ofMinutes(1);

    private final Map<String, SteppedScenario> scenarios;
    private final Map<String, Entry> runs = new ConcurrentHashMap<>();
    /** Runs whose threads are starting, by run id → owner. Counted in the limits. Guarded by {@code limits}. */
    private final Map<String, String> starting = new HashMap<>();
    /** Recent start times per connection, for the start rate limit. Guarded by {@code limits}. */
    private final Map<String, Deque<Instant>> recentStarts = new HashMap<>();

    private final Object limits = new Object();
    private final StepperProperties properties;
    private final Clock clock;

    @Autowired
    public StepperServiceImpl(List<SteppedScenario> scenarios, StepperProperties properties) {
        this(scenarios, properties, Clock.systemUTC());
    }

    StepperServiceImpl(List<SteppedScenario> scenarios, StepperProperties properties, Clock clock) {
        this.scenarios =
                scenarios.stream().collect(Collectors.toUnmodifiableMap(SteppedScenario::id, Function.identity()));
        this.properties = properties;
        this.clock = clock;
    }

    @Override
    public List<String> scenarioIds() {
        return scenarios.keySet().stream().sorted().toList();
    }

    @Override
    public Duration idleTimeout() {
        return properties.idleTimeout();
    }

    @Override
    public RunSnapshot start(String connectionId, String scenarioId, RunListener listener) {
        SteppedScenario scenario = scenarioId == null ? null : scenarios.get(scenarioId);
        if (scenario == null) {
            throw new StepperException(StepperError.UNKNOWN_SCENARIO, "Unknown scenario " + scenarioId);
        }
        String runId = UUID.randomUUID().toString();
        reserve(connectionId, runId);
        try {
            // Outside the limits monitor: starting threads waits for them, and other starts should not queue behind it.
            SteppedRun run = SteppedRun.start(runId, connectionId, scenario, clock.instant(), properties.stepTimeout());
            runs.put(runId, new Entry(run, listener));
            return run.snapshot();
        } finally {
            synchronized (limits) {
                starting.remove(runId);
            }
        }
    }

    @Override
    public RunSnapshot step(String connectionId, String runId, String threadName) {
        SteppedRun run = owned(connectionId, runId);
        try {
            RunSnapshot snapshot = run.step(threadName, properties.stepTimeout(), clock.instant());
            if (snapshot.finished()) {
                runs.remove(runId);
            }
            return snapshot;
        } catch (StepperException e) {
            if (e.getError() == StepperError.STEP_TIMEOUT || e.getError() == StepperError.RUN_NOT_FOUND) {
                // The run stopped itself (timeout) or was stopped concurrently: it cannot be used any more.
                runs.remove(runId);
            }
            throw e;
        }
    }

    @Override
    public void cancel(String connectionId, String runId) {
        SteppedRun run = owned(connectionId, runId);
        if (runs.remove(runId) != null) {
            run.cancel();
        }
    }

    @Override
    public int disconnect(String connectionId) {
        List<SteppedRun> stopped = new ArrayList<>();
        runs.forEach((runId, entry) -> {
            if (entry.run().ownerId().equals(connectionId) && runs.remove(runId, entry)) {
                stopped.add(entry.run());
            }
        });
        synchronized (limits) {
            recentStarts.remove(connectionId);
        }
        stopped.forEach(SteppedRun::cancel);
        return stopped.size();
    }

    @Override
    @Scheduled(fixedDelayString = "${lab.stepper.cleanup-interval:15s}")
    public int expireIdleRuns() {
        Instant cutoff = clock.instant().minus(properties.idleTimeout());
        List<Entry> expired = new ArrayList<>();
        for (Map.Entry<String, Entry> item : runs.entrySet()) {
            Entry entry = item.getValue();
            // The idle check is repeated under the run's lock, so a step in progress keeps the run alive.
            if (entry.run().stopIfIdleSince(cutoff)) {
                runs.remove(item.getKey(), entry);
                expired.add(entry);
            }
        }
        // Every run is cleaned up first; a slow connection can only delay its own notice.
        expired.forEach(StepperServiceImpl::notifyExpired);
        return expired.size();
    }

    @Override
    public int activeRuns() {
        return runs.size();
    }

    @PreDestroy
    void stopAll() {
        runs.values().forEach(entry -> entry.run().cancel());
        runs.clear();
    }

    /** Checks the limits and holds a place for the run, atomically, so concurrent starts cannot overshoot them. */
    private void reserve(String connectionId, String runId) {
        synchronized (limits) {
            Instant now = clock.instant();
            Deque<Instant> starts = recentStarts.computeIfAbsent(connectionId, id -> new ArrayDeque<>());
            while (!starts.isEmpty() && !starts.peekFirst().isAfter(now.minus(START_RATE_WINDOW))) {
                starts.pollFirst();
            }
            if (starts.size() >= properties.maxStartsPerMinute()) {
                throw new StepperException(StepperError.RATE_LIMITED, "Too many runs started; wait a moment");
            }
            long owned = runs.values().stream()
                            .filter(entry -> entry.run().ownerId().equals(connectionId))
                            .count()
                    + starting.values().stream().filter(connectionId::equals).count();
            if (owned >= properties.maxRunsPerConnection()) {
                throw new StepperException(StepperError.RUN_LIMIT, "Too many runs on this connection");
            }
            if (runs.size() + starting.size() >= properties.maxRuns()) {
                throw new StepperException(StepperError.CAPACITY, "The server is running too many lab runs");
            }
            starts.addLast(now);
            starting.put(runId, connectionId);
        }
    }

    /** Unknown and foreign runs give the same error on purpose (see {@link StepperService}). */
    private SteppedRun owned(String connectionId, String runId) {
        Entry entry = runId == null ? null : runs.get(runId);
        if (entry == null || !entry.run().ownerId().equals(connectionId)) {
            throw new StepperException(StepperError.RUN_NOT_FOUND, "No such run on this connection");
        }
        return entry.run();
    }

    private static void notifyExpired(Entry entry) {
        try {
            entry.listener().expired(entry.run().id());
        } catch (RuntimeException e) {
            // The connection may be gone already; the run is cleaned up either way.
            log.debug("Could not notify that run {} expired", entry.run().id(), e);
        }
    }

    private record Entry(SteppedRun run, RunListener listener) {}
}
