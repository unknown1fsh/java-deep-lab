package com.javadeeplab.stepper.scenario;

/**
 * The point where a stepped thread stops and waits for the learner. A scenario calls it before every action it
 * wants the learner to trigger.
 */
@FunctionalInterface
public interface Checkpoint {

    /**
     * Announces the next action and parks the calling thread until the learner steps it.
     *
     * @param step short, stable name of the action that runs once the thread is released, e.g. {@code read}
     * @throws InterruptedException when the run is cancelled or abandoned while the thread waits
     */
    void reach(String step) throws InterruptedException;
}
