package com.javadeeplab.javacore.identity.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The {@code ==} versus {@code equals} experiments of the String pool and Integer cache lab, by URL slug. */
public enum IdentityExperiment {
    /** Two string literals with the same text: one pooled object. */
    TWO_LITERALS("two-literals"),
    /** BREAK: {@code new String("java")} is a new object, so {@code ==} with the literal is false. */
    NEW_STRING("new-string"),
    /** FIX: {@code intern()} returns the pooled object. */
    INTERN("intern"),
    /** COMPARE: {@code "ja" + "va"} is folded by the compiler into the literal {@code "java"}. */
    COMPILE_TIME_CONCAT("compile-time-concat"),
    /** COMPARE: concatenation with a variable runs at run time and builds a new object. */
    RUNTIME_CONCAT("runtime-concat"),
    /** Autoboxing 127 twice: {@code Integer.valueOf} returns the cached object. */
    INTEGER_127("integer-127"),
    /** BREAK: autoboxing 128 twice builds two objects when the cache ends at 127, the JVM default. */
    INTEGER_128("integer-128");

    private final String slug;

    IdentityExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static IdentityExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Identity experiment", slug));
    }
}
