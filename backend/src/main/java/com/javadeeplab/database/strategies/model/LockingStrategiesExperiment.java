package com.javadeeplab.database.strategies.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the locking strategies lab, by URL slug. */
public enum LockingStrategiesExperiment {
    /** Both transactions read stock 10, A writes 7 and commits, B writes 6 and commits: the lost update. */
    NO_LOCK("no-lock"),
    /** Each transaction runs UPDATE stock = stock - ? WHERE run_id = ? AND stock >= ?: A leaves 7, B leaves 3. */
    ATOMIC_UPDATE("atomic-update"),
    /** Both read stock 10 version 0; A's versioned UPDATE matches 1 row, B's stale versioned UPDATE matches 0. */
    OPTIMISTIC_VERSION("optimistic-version"),
    /** Like optimistic-version, then B re-reads stock 7 version 1 and retries to commit stock 3. */
    OPTIMISTIC_RETRY("optimistic-retry"),
    /** A holds SELECT ... FOR UPDATE; B's SELECT ... FOR UPDATE NOWAIT fails at once with SQLSTATE 55P03. */
    PESSIMISTIC_NOWAIT("pessimistic-nowait"),
    /** Both transactions are REPEATABLE READ; B's UPDATE of the row A committed fails with SQLSTATE 40001. */
    REPEATABLE_READ("repeatable-read"),
    /** Both transactions are SERIALIZABLE; B's UPDATE of the row A committed fails with SQLSTATE 40001. */
    SERIALIZABLE("serializable"),
    /** A takes pg_try_advisory_xact_lock on the run id key; B's try returns false, so B does not write. */
    ADVISORY_LOCK("advisory-lock"),
    /** Runs all eight strategies sequentially and compares final stock and B outcome. */
    COMPARE("compare");

    private final String slug;

    LockingStrategiesExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static LockingStrategiesExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Locking strategies experiment", slug));
    }
}
