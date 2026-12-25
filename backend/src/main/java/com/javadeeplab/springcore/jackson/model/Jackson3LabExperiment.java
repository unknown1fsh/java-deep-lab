package com.javadeeplab.springcore.jackson.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the Jackson 3 defaults lab, by URL slug. */
public enum Jackson3LabExperiment {
    /** COMPARE: java.time values are ISO-8601 strings in Jackson 3 and numeric timestamps in Jackson 2. */
    DATES("dates"),
    /** COMPARE: SORT_PROPERTIES_ALPHABETICALLY is true in Jackson 3 and false in Jackson 2. */
    PROPERTY_ORDER("property-order"),
    /** COMPARE: FAIL_ON_NULL_FOR_PRIMITIVES is true in Jackson 3 and false in Jackson 2. */
    NULL_PRIMITIVE("null-primitive"),
    /** COMPARE: FAIL_ON_TRAILING_TOKENS is true in Jackson 3 and false in Jackson 2. */
    TRAILING_TOKENS("trailing-tokens"),
    /** COMPARE: FAIL_ON_UNKNOWN_PROPERTIES is false by default in Jackson 3 and true in Jackson 2. */
    UNKNOWN_PROPERTIES("unknown-properties"),
    /** COMPARE: JacksonException is an unchecked RuntimeException in Jackson 3. */
    EXCEPTIONS("exceptions");

    private final String slug;

    Jackson3LabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static Jackson3LabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Jackson 3 experiment", slug));
    }
}
