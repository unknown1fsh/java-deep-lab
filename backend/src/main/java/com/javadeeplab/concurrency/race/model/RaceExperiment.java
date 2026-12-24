package com.javadeeplab.concurrency.race.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the thread timeline and race condition lab, by URL slug. */
public enum RaceExperiment {
    /** BREAK: two threads read 0 before either writes 1, so one increment is lost (expected 2, actual 1). */
    LOST_UPDATE("lost-update"),
    /** FIX: read and write inside {@code synchronized (lock)} make both increments count (expected 2, actual 2). */
    SYNCHRONIZED_FIX("synchronized-fix"),
    /** FIX: {@code AtomicInteger.incrementAndGet()} makes both increments count with CAS (expected 2, actual 2). */
    ATOMIC_FIX("atomic-fix"),
    /** COMPARE: four threads each run 10 000 plain {@code counter++} operations; the result varies per run. */
    UNSYNCHRONIZED_LOOP("unsynchronized-loop");

    private final String slug;

    RaceExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static RaceExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Race experiment", slug));
    }
}
