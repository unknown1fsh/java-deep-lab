package com.javadeeplab.stepper.engine;

import java.time.Duration;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

import com.javadeeplab.stepper.scenario.Checkpoint;

/**
 * The gate of one worker thread. The worker parks in {@link #reach(String)}; the control channel lets it run one step
 * with {@link #release()} and waits in {@link #awaitParked(Duration)} until it parks again or finishes.
 * <p>
 * The two semaphores also order memory: whatever the worker wrote before parking is visible to the thread that saw it
 * park, so snapshots never show stale values.
 */
final class StepGate implements Checkpoint {

    private final Semaphore go = new Semaphore(0);
    private final Semaphore parked = new Semaphore(0);
    private volatile String nextStep;
    private volatile boolean finished;
    private volatile boolean failed;

    @Override
    public void reach(String step) throws InterruptedException {
        nextStep = step;
        parked.release();
        go.acquire();
    }

    /** Called by the worker as its last action, whether the body returned or threw. */
    void finish(boolean failed) {
        nextStep = null;
        this.failed = failed;
        finished = true;
        parked.release();
    }

    void release() {
        go.release();
    }

    /** True when the worker parked at its next checkpoint (or finished) within the timeout. */
    boolean awaitParked(Duration timeout) throws InterruptedException {
        return parked.tryAcquire(timeout.toMillis(), TimeUnit.MILLISECONDS);
    }

    String nextStep() {
        return nextStep;
    }

    boolean finished() {
        return finished;
    }

    boolean failed() {
        return failed;
    }
}
