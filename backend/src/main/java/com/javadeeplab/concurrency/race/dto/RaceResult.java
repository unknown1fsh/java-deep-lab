package com.javadeeplab.concurrency.race.dto;

import java.util.List;

/**
 * What one race experiment observed while real worker threads ran in this JVM: the thread timeline serialized into
 * {@code data.threads} and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param threads the lanes, every recorded step and the counter the threads left behind
 * @param calculations the facts checked against the observed counter
 */
public record RaceResult(String experiment, Threads threads, List<Calculation> calculations) {

    /**
     * The observed thread timeline of one experiment, serialized into {@code data.threads}.
     *
     * @param lanes the worker threads that really ran, named {@code worker-A}, {@code worker-B}, ...
     * @param steps every step the threads recorded, in real global order
     * @param expected the counter value the lab teaches as the correct total
     * @param actual the counter value the threads really left behind
     * @param lostUpdates {@code expected - actual}: increments overwritten before they could be counted
     */
    public record Threads(List<Lane> lanes, List<Step> steps, String expected, String actual, int lostUpdates) {}

    /** One worker lane in the timeline. */
    public record Lane(String name) {}

    /**
     * One step a worker thread really took.
     *
     * @param seq the real global step order, starting at 1
     * @param lane the name of the thread that took the step
     * @param action {@code START}, {@code READ}, {@code WAIT}, {@code WRITE}, {@code LOCK}, {@code UNLOCK}, {@code CAS}
     *     or {@code END}
     * @param value the counter value the step observed or wrote, as text
     * @param note a short human-readable description of the step, or {@code null}
     */
    public record Step(int seq, String lane, String action, String value, String note) {}

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed from the worker threads
     * @param type the value's type: {@code Integer}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
