package com.javadeeplab.concurrency.race.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import com.javadeeplab.concurrency.race.dto.RaceResult.Step;

/**
 * Records every step the real worker threads take while a race experiment runs in this JVM. The threads of
 * {@link RaceWorker} call these methods themselves, so the steps in {@code data.threads.steps} are observed, never
 * simulated. Every step gets the next global sequence number and threads may call the methods concurrently.
 */
final class RaceRecorder {

    static final String START = "START";
    static final String READ = "READ";
    static final String WAIT = "WAIT";
    static final String WRITE = "WRITE";
    static final String LOCK = "LOCK";
    static final String UNLOCK = "UNLOCK";
    static final String CAS = "CAS";
    static final String END = "END";

    private final AtomicInteger sequence = new AtomicInteger();
    private final List<Step> steps = Collections.synchronizedList(new ArrayList<>());

    /** Records that the thread started its work. */
    void start(String lane) {
        record(lane, START, "", "started");
    }

    /** Records that the thread read {@code value} from the shared counter. */
    void read(String lane, int value) {
        record(lane, READ, String.valueOf(value), "read counter = " + value);
    }

    /** Records that the thread is about to wait at the barrier. */
    void waiting(String lane) {
        record(lane, WAIT, "", "waiting at the barrier");
    }

    /** Records that the thread wrote {@code value} to the shared counter. */
    void write(String lane, int value) {
        record(lane, WRITE, String.valueOf(value), "wrote counter = " + value);
    }

    /** Records that the thread acquired the monitor. */
    void lock(String lane) {
        record(lane, LOCK, "", "acquired the lock");
    }

    /** Records that the thread released the monitor. */
    void unlock(String lane) {
        record(lane, UNLOCK, "", "released the lock");
    }

    /** Records the value an atomic compare-and-swap returned to the thread. */
    void cas(String lane, int value) {
        record(lane, CAS, String.valueOf(value), "compare-and-swap -> " + value);
    }

    /** Records that the thread finished, next to the counter value it saw as it left. */
    void end(String lane, int value) {
        record(lane, END, String.valueOf(value), "finished");
    }

    /** Every recorded step in real global order. */
    List<Step> steps() {
        synchronized (steps) {
            return List.copyOf(steps);
        }
    }

    private void record(String lane, String action, String value, String note) {
        // Assigning the sequence number and appending under one lock keeps list order equal to sequence order.
        synchronized (steps) {
            steps.add(new Step(sequence.incrementAndGet(), lane, action, value, note));
        }
    }
}
