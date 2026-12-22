package com.javadeeplab.stepper.engine;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;

import com.javadeeplab.stepper.exception.StepperException;
import com.javadeeplab.stepper.exception.StepperException.StepperError;
import com.javadeeplab.stepper.model.RunSnapshot;
import com.javadeeplab.stepper.scenario.SteppedScenario;

/**
 * One run of a {@link SteppedScenario}: a real platform thread per scenario thread, each parked at a
 * {@link StepGate} until the learner steps it.
 * <p>
 * Steps, cancellation and expiry all go through one lock, so a step always sees the run as the previous step left
 * it, and a run is never stopped in the middle of a step. A stopped run stays stopped: every later command fails.
 */
public final class SteppedRun {

    /** Verdict when a scenario thread threw instead of finishing: a bug in the scenario, not a lesson. */
    public static final String FAILED = "FAILED";

    private static final Duration JOIN_TIMEOUT = Duration.ofSeconds(1);
    private static final Duration SETTLE_TIMEOUT = Duration.ofMillis(100);

    private final String id;
    private final String ownerId;
    private final SteppedScenario scenario;
    private final SteppedScenario.Instance instance;
    private final Map<String, Worker> workers = new LinkedHashMap<>();
    private final List<String> history = new ArrayList<>();
    private final ReentrantLock lock = new ReentrantLock();
    private volatile Instant lastActivity;
    /** Guarded by {@link #lock}. */
    private boolean stopped;

    private SteppedRun(String id, String ownerId, SteppedScenario scenario, Instant now) {
        this.id = id;
        this.ownerId = ownerId;
        this.scenario = scenario;
        this.instance = scenario.newInstance();
        this.lastActivity = now;
        for (String name : scenario.threadNames()) {
            StepGate gate = new StepGate();
            Thread thread = Thread.ofPlatform()
                    .name("lab-step-" + id.substring(0, Math.min(8, id.length())) + "-" + name)
                    .daemon(true)
                    .unstarted(() -> runWorker(name, gate));
            workers.put(name, new Worker(gate, thread));
        }
    }

    /**
     * Starts every thread and returns once each is parked at its first checkpoint.
     *
     * @throws StepperException {@code STEP_TIMEOUT} when a thread does not reach its first checkpoint in time
     */
    public static SteppedRun start(String id, String ownerId, SteppedScenario scenario, Instant now, Duration timeout) {
        SteppedRun run = new SteppedRun(id, ownerId, scenario, now);
        try {
            run.workers.values().forEach(worker -> worker.thread().start());
            for (Worker worker : run.workers.values()) {
                if (!run.awaitParked(worker, timeout)) {
                    throw new StepperException(StepperError.STEP_TIMEOUT, "Scenario did not reach its first step");
                }
                run.settle(worker);
            }
            return run;
        } catch (RuntimeException | Error e) {
            // Includes a failed Thread.start(): workers already started must not stay parked forever.
            run.cancel();
            throw e;
        }
    }

    /**
     * Lets one thread run its next step and returns the run as that step left it.
     * <p>
     * A step that does not finish in time stops the run for good: a late worker would otherwise leave a stale
     * "parked" signal that the next step would mistake for its own.
     *
     * @throws StepperException {@code RUN_NOT_FOUND} once the run is stopped, {@code UNKNOWN_THREAD},
     *     {@code THREAD_FINISHED} or {@code STEP_TIMEOUT}
     */
    public RunSnapshot step(String threadName, Duration timeout, Instant now) {
        lock.lock();
        try {
            if (stopped) {
                throw new StepperException(StepperError.RUN_NOT_FOUND, "No such run on this connection");
            }
            Worker worker = workers.get(threadName);
            if (worker == null) {
                throw new StepperException(StepperError.UNKNOWN_THREAD, "No thread named " + threadName);
            }
            if (worker.gate().finished()) {
                throw new StepperException(StepperError.THREAD_FINISHED, "Thread " + threadName + " has finished");
            }
            history.add(threadName + ":" + worker.gate().nextStep());
            worker.gate().release();
            if (!awaitParked(worker, timeout)) {
                stopLocked();
                throw new StepperException(StepperError.STEP_TIMEOUT, "Step did not finish in time; run stopped");
            }
            if (worker.gate().finished()) {
                join(worker.thread());
            } else {
                settle(worker);
            }
            lastActivity = now;
            return snapshotLocked();
        } finally {
            lock.unlock();
        }
    }

    public RunSnapshot snapshot() {
        lock.lock();
        try {
            return snapshotLocked();
        } finally {
            lock.unlock();
        }
    }

    /** Stops every thread that has not finished, after any step in progress. Safe to call more than once. */
    public void cancel() {
        lock.lock();
        try {
            stopLocked();
        } finally {
            lock.unlock();
        }
        workers.values().forEach(worker -> join(worker.thread()));
    }

    /**
     * Stops the run if its last command was before {@code cutoff}. The check and the stop happen under the step lock,
     * so a step that is running or has just refreshed the activity time keeps the run alive.
     *
     * @return true when this call stopped the run
     */
    public boolean stopIfIdleSince(Instant cutoff) {
        lock.lock();
        try {
            if (stopped || !lastActivity.isBefore(cutoff)) {
                return false;
            }
            stopLocked();
        } finally {
            lock.unlock();
        }
        workers.values().forEach(worker -> join(worker.thread()));
        return true;
    }

    public boolean finished() {
        return workers.values().stream().allMatch(worker -> worker.gate().finished());
    }

    public String id() {
        return id;
    }

    public String ownerId() {
        return ownerId;
    }

    public Instant lastActivity() {
        return lastActivity;
    }

    private RunSnapshot snapshotLocked() {
        List<RunSnapshot.ThreadSnapshot> threads = new ArrayList<>();
        workers.forEach((name, worker) -> threads.add(new RunSnapshot.ThreadSnapshot(
                name,
                worker.gate().nextStep(),
                worker.gate().finished(),
                worker.thread().getState().name(),
                instance.localState(name))));
        boolean finished = finished();
        String verdict = null;
        if (finished) {
            boolean failed =
                    workers.values().stream().anyMatch(worker -> worker.gate().failed());
            verdict = failed ? FAILED : instance.verdict();
        }
        return new RunSnapshot(
                id,
                scenario.id(),
                List.copyOf(threads),
                instance.sharedState(),
                List.copyOf(history),
                finished,
                verdict);
    }

    private void runWorker(String name, StepGate gate) {
        boolean failed = false;
        try {
            instance.run(name, gate);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            failed = true;
        } catch (RuntimeException e) {
            failed = true;
        } finally {
            gate.finish(failed);
        }
    }

    private void stopLocked() {
        stopped = true;
        workers.values().forEach(worker -> worker.thread().interrupt());
    }

    /**
     * The worker signals "parked" just before it blocks, so for a moment it is still RUNNABLE. Wait briefly until the
     * JVM reports it blocked, so the snapshot shows the learner the state the thread is really in.
     */
    private void settle(Worker worker) {
        long deadline = System.nanoTime() + SETTLE_TIMEOUT.toNanos();
        while (worker.thread().getState() == Thread.State.RUNNABLE && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }
    }

    private boolean awaitParked(Worker worker, Duration timeout) {
        try {
            return worker.gate().awaitParked(timeout);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private static void join(Thread thread) {
        try {
            thread.join(JOIN_TIMEOUT);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private record Worker(StepGate gate, Thread thread) {}
}
