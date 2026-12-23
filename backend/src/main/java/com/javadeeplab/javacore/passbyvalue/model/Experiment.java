package com.javadeeplab.javacore.passbyvalue.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The pass-by-value experiments, addressed by their URL slug. */
public enum Experiment {
    /** BREAK: swapping two parameters does not swap the caller's variables. */
    SWAP("swap"),
    /** UNDERSTAND: changing the object a parameter points to is visible to the caller. */
    MUTATE("mutate"),
    /** UNDERSTAND: pointing a parameter at a new object is not visible to the caller. */
    REASSIGN("reassign"),
    /** FIX: return the new references and let the caller assign them. */
    RETURN_NEW("return-new");

    private final String slug;

    Experiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static Experiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Pass-by-value experiment", slug));
    }
}
