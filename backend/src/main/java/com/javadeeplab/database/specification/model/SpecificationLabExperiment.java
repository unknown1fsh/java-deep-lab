package com.javadeeplab.database.specification.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the Dynamic Query Builder lab, by URL slug. */
public enum SpecificationLabExperiment {
    /** A simple AND of category and price turned into a Spring Data JPA Specification. */
    AND_FILTER("and-filter"),
    /** A nested OR / AND / NOT / LIKE tree turned into a Specification recursively. */
    OR_TREE("or-tree"),
    /** A tree naming internalCost is rejected by the allowlist before any SQL runs. */
    REJECTED_FIELD("rejected-field"),
    /** The same filter on a Page (2 SQL statements) and a Slice (1 SQL statement) with page size 5. */
    PAGE_VS_SLICE("page-vs-slice"),
    /** The same filter rendered to parameterized native SQL and shown with EXPLAIN (FORMAT JSON). */
    EXPLAIN("explain");

    private final String slug;

    SpecificationLabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static SpecificationLabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Specification experiment", slug));
    }
}
