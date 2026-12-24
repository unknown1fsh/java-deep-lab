package com.javadeeplab.database.nplusone.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the N+1 query lab, by URL slug. */
public enum NPlusOneLabExperiment {
    /** BREAK: a lazy @OneToMany collection touched in a loop runs 1 + 100 SELECT statements. */
    NAIVE_LOOP("naive-loop"),
    /** FIX: LEFT JOIN FETCH loads the 100 orders and their 200 lines in one SELECT. */
    JOIN_FETCH("join-fetch"),
    /** FIX: an @EntityGraph on the repository method loads the lines in one SELECT. */
    ENTITY_GRAPH("entity-graph"),
    /** FIX: session batch fetching loads the lines in groups of 25, so 1 + 4 SELECT statements. */
    BATCH_SIZE("batch-size"),
    /** FIX: a constructor-expression DTO projection counts the lines with no entity loaded. */
    DTO_PROJECTION("dto-projection");

    private final String slug;

    NPlusOneLabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static NPlusOneLabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("N+1 query experiment", slug));
    }
}
