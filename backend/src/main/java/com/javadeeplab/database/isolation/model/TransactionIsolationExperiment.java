package com.javadeeplab.database.isolation.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the transaction isolation lab, by URL slug. */
public enum TransactionIsolationExperiment {
    /** PostgreSQL treats READ UNCOMMITTED as READ COMMITTED, so A never sees the uncommitted 500. */
    DIRTY_READ("dirty-read"),
    /** READ COMMITTED lets B commit a new value between A's two reads: the second read changes. */
    NON_REPEATABLE_READ_COMMITTED("non-repeatable-read-committed"),
    /** REPEATABLE READ keeps A's snapshot for both reads: the second read stays 100. */
    NON_REPEATABLE_READ_REPEATABLE("non-repeatable-read-repeatable"),
    /** READ COMMITTED lets B's committed INSERT appear in A's second count. */
    PHANTOM_READ_COMMITTED("phantom-read-committed"),
    /** REPEATABLE READ uses one snapshot for both counts, so the committed INSERT is not a phantom. */
    PHANTOM_READ_REPEATABLE("phantom-read-repeatable"),
    /** Both read 100, A commits 110, B writes its stale 100 + 20 and loses A's update. */
    LOST_UPDATE_COMMITTED("lost-update-committed"),
    /** B's UPDATE fails with SQLSTATE 40001 on the concurrently updated row, so 110 survives. */
    LOST_UPDATE_REPEATABLE("lost-update-repeatable"),
    /** Both doctors go off call at REPEATABLE READ: both commits succeed and the on-call count is 0. */
    WRITE_SKEW_REPEATABLE("write-skew-repeatable"),
    /** SERIALIZABLE detects the read/write cycle and aborts B with SQLSTATE 40001: one doctor stays on call. */
    WRITE_SKEW_SERIALIZABLE("write-skew-serializable");

    private final String slug;

    TransactionIsolationExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static TransactionIsolationExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Isolation experiment", slug));
    }
}
