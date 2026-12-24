package com.javadeeplab.javacore.equality.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the equals & hashCode lab, by URL slug. */
public enum EqualityExperiment {
    /** BREAK: a class without equals or hashCode compares by identity. */
    NO_OVERRIDE("no-override"),
    /** BREAK: equals is overridden, hashCode is not, so a HashSet keeps both copies. */
    EQUALS_ONLY("equals-only"),
    /** FIX: overriding both with Objects.equals and Objects.hash keeps one copy in the set. */
    EQUALS_AND_HASH_CODE("equals-and-hash-code"),
    /** FIX: a record writes equals and hashCode from its components. */
    RECORD_POINT("record-point"),
    /** BREAK: changing a field after insertion moves the key out of its bucket. */
    MUTABLE_KEY("mutable-key"),
    /** COMPARE: a constant hashCode is correct but puts every key in one bucket. */
    CONSTANT_HASH_CODE("constant-hash-code");

    private final String slug;

    EqualityExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static EqualityExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Equality experiment", slug));
    }
}
