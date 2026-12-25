package com.javadeeplab.database.fkindex.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the foreign key index lab, by URL slug. */
public enum FkIndexExperiment {
    /** No index on lab_fk_child(parent_id): deleting childless parent 501 scans the whole child table once. */
    NO_INDEX("no-index"),
    /** An index on lab_fk_child(parent_id) lets the RI check of the same delete use one index scan. */
    WITH_INDEX("with-index"),
    /** Deleting 20 childless parents scans the child table 20 times without an index and 20 index scans with one. */
    BATCH_DELETE("batch-delete"),
    /** The catalog query finds the foreign key whose leading column has no matching leading index. */
    FIND_MISSING("find-missing");

    private final String slug;

    FkIndexExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static FkIndexExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Foreign key index experiment", slug));
    }
}
