package com.javadeeplab.database.pessimistic.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the pessimistic locking lab, by URL slug. */
public enum PessimisticLockingExperiment {
    /** A holds job-1 FOR UPDATE; B's PESSIMISTIC_WRITE waits until its 200 ms lock_timeout fails with 55P03. */
    LOCK_TIMEOUT("lock-timeout"),
    /** A holds job-1 FOR UPDATE; B's PESSIMISTIC_WRITE with NOWAIT fails immediately with 55P03. */
    NOWAIT("nowait"),
    /** A locks job-1 and job-2 FOR UPDATE; B's PESSIMISTIC_WRITE SKIP LOCKED query takes job-3 to job-5. */
    SKIP_LOCKED("skip-locked"),
    /** A holds job-1 FOR SHARE; B's FOR SHARE NOWAIT succeeds while B's FOR UPDATE NOWAIT fails with 55P03. */
    SHARED_READ("shared-read"),
    /** A locks job-1 FOR UPDATE and commits; B's PESSIMISTIC_WRITE NOWAIT then succeeds. */
    AFTER_COMMIT("after-commit");

    private final String slug;

    PessimisticLockingExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static PessimisticLockingExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Pessimistic locking experiment", slug));
    }
}
