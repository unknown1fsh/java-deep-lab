package com.javadeeplab.database.rollback.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the transaction rollback lab, by URL slug. */
public enum TransactionRollbackExperiment {
    /** An unchecked exception leaves the proxy, so Spring rolls the transaction back: 0 rows. */
    RUNTIME_EXCEPTION("runtime-exception"),
    /** A checked exception commits by default because Spring only rolls back on unchecked exceptions and errors: 1 row. */
    CHECKED_EXCEPTION("checked-exception"),
    /** rollbackFor names the checked exception, so the proxy rolls the transaction back: 0 rows. */
    ROLLBACK_FOR("rollback-for"),
    /** noRollbackFor names IllegalArgumentException, so the proxy commits despite the runtime exception: 1 row. */
    NO_ROLLBACK_FOR("no-rollback-for"),
    /** The method catches the runtime exception itself; nothing reaches the proxy, so the transaction commits: 1 row. */
    CAUGHT_INSIDE("caught-inside"),
    /** The inner REQUIRED call marks the shared transaction rollback-only; the outer commit throws: 0 rows. */
    UNEXPECTED_ROLLBACK("unexpected-rollback"),
    /** An Error leaves the proxy, so Spring rolls the transaction back: 0 rows. */
    ERROR("error"),
    /** setRollbackOnly() marks the transaction rollback-only, so the proxy rolls back with no exception: 0 rows. */
    SET_ROLLBACK_ONLY("set-rollback-only");

    private final String slug;

    TransactionRollbackExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static TransactionRollbackExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Rollback experiment", slug));
    }
}
