package com.javadeeplab.stepper.scenario;

import java.util.List;
import java.util.Map;

/**
 * A concurrency scenario whose threads the learner moves forward one step at a time (TE-05). Implementations are
 * Spring beans; the control channel finds them by {@link #id()}.
 */
public interface SteppedScenario {

    /** Stable id the client starts the scenario with, e.g. {@code lost-update}. */
    String id();

    /** Names of the threads, in the order they are shown. */
    List<String> threadNames();

    /** Fresh shared state for one run. */
    Instance newInstance();

    /** The state of one run. Its methods are called from the worker threads and from the control channel. */
    interface Instance {

        /** The body of one thread. It calls {@link Checkpoint#reach(String)} before every step. */
        void run(String threadName, Checkpoint checkpoint) throws InterruptedException;

        /** Values all threads share, as the learner should see them now. */
        Map<String, Object> sharedState();

        /** Values only this thread sees (its local variables). */
        Map<String, Object> localState(String threadName);

        /** Outcome once every thread has finished, e.g. {@code LOST_UPDATE}. */
        String verdict();
    }
}
