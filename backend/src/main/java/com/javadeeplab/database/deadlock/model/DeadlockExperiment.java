package com.javadeeplab.database.deadlock.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the deadlock lab, by URL slug. */
public enum DeadlockExperiment {
    /** A locks account-1 and B locks account-2, then each asks for the other row: PostgreSQL aborts one with 40P01. */
    DEADLOCK("deadlock"),
    /** Both lock account-1 then account-2 in the same order: B waits for A, nobody deadlocks, both commit. */
    CONSISTENT_ORDER("consistent-order"),
    /** A holds account-1 while B waits on it; the observer reads pg_locks and pg_blocking_pids for B, then both roll back. */
    BLOCKING_VIEW("blocking-view");

    private final String slug;

    DeadlockExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static DeadlockExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Deadlock experiment", slug));
    }
}
