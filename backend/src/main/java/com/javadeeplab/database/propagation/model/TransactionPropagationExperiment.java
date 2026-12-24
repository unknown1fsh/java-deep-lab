package com.javadeeplab.database.propagation.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the transaction propagation lab, by URL slug. */
public enum TransactionPropagationExperiment {
    /** REQUIRED joins the outer transaction, so when the outer rolls back both rows disappear. */
    REQUIRED("required"),
    /** SUPPORTS with no outer transaction runs without an actual transaction, so the insert auto-commits. */
    SUPPORTS("supports"),
    /** MANDATORY with no outer transaction is rejected before the method body runs: 0 rows. */
    MANDATORY("mandatory"),
    /** REQUIRES_NEW suspends the outer transaction, commits the inner row, and the outer rollback keeps it. */
    REQUIRES_NEW("requires-new"),
    /** NOT_SUPPORTED suspends the outer transaction, runs the insert without one, and the inner row survives. */
    NOT_SUPPORTED("not-supported"),
    /** NEVER inside an outer transaction is rejected and the outer transaction rolls back: 0 rows. */
    NEVER("never"),
    /** NESTED runs on a JDBC savepoint: the inner rollback undoes only the inner row while the outer commits. */
    NESTED("nested");

    private final String slug;

    TransactionPropagationExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static TransactionPropagationExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Propagation experiment", slug));
    }
}
