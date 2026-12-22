package com.javadeeplab.stepper.service;

import java.time.Duration;
import java.util.List;

import com.javadeeplab.stepper.model.RunSnapshot;

/**
 * Runs of step-by-step concurrency scenarios (TE-05).
 * <p>
 * Every run belongs to the connection that started it. Commands from any other connection get
 * {@code RUN_NOT_FOUND}, the same answer as for a run that does not exist, so run ids cannot be probed.
 */
public interface StepperService {

    /** Ids of the scenarios a client may start. */
    List<String> scenarioIds();

    /** How long a run may sit without a command before it is cleaned up. */
    Duration idleTimeout();

    /**
     * Starts a run owned by {@code connectionId}.
     *
     * @param listener told when the run is cleaned up because it was abandoned
     */
    RunSnapshot start(String connectionId, String scenarioId, RunListener listener);

    /** Moves one thread of an owned run forward by one step. A run is released as soon as it finishes. */
    RunSnapshot step(String connectionId, String runId, String threadName);

    /** Stops an owned run and releases its threads. */
    void cancel(String connectionId, String runId);

    /** Stops every run of a connection that closed. Returns how many runs were stopped. */
    int disconnect(String connectionId);

    /** Stops runs idle for longer than {@link #idleTimeout()}. Returns how many runs were stopped. */
    int expireIdleRuns();

    /** Runs currently held, across all connections. */
    int activeRuns();

    /** Callback of one run. */
    @FunctionalInterface
    interface RunListener {

        /** The run was abandoned and has been cleaned up. */
        void expired(String runId);
    }
}
