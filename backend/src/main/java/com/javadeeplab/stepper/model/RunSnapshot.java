package com.javadeeplab.stepper.model;

import java.util.List;
import java.util.Map;

/**
 * What the learner sees of a run after each command.
 *
 * @param history steps carried out so far, in order, as {@code thread:step}
 * @param verdict scenario outcome once {@code finished}, otherwise {@code null}
 */
public record RunSnapshot(
        String runId,
        String scenario,
        List<ThreadSnapshot> threads,
        Map<String, Object> shared,
        List<String> history,
        boolean finished,
        String verdict) {

    /**
     * @param nextStep the step the thread waits to run, {@code null} once it finished
     * @param jvmState real {@link Thread.State} of the worker, e.g. {@code WAITING} while it is parked
     * @param local the thread's local variables
     */
    public record ThreadSnapshot(
            String name, String nextStep, boolean finished, String jvmState, Map<String, Object> local) {}
}
