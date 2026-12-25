package com.javadeeplab.database.optimistic.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the optimistic locking lab, by URL slug. */
public enum OptimisticLockingExperiment {
    /** Both users read stock 10 version 0; A commutes 7 and B merges its stale 6: the last writer overwrites A. */
    WITHOUT_VERSION("without-version"),
    /** @Version makes B's stale UPDATE match 0 rows, so B fails with an optimistic lock exception and 7 stays. */
    WITH_VERSION("with-version"),
    /** B fails, re-reads stock 7 version 1, subtracts 4 in a new transaction and commits stock 3 version 2. */
    RETRY("retry"),
    /** Like with-version, capturing the SQL text of B's failed UPDATE to show the version predicate and 0 rows. */
    VERSION_SQL("version-sql");

    private final String slug;

    OptimisticLockingExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static OptimisticLockingExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Optimistic locking experiment", slug));
    }
}
