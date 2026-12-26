package com.javadeeplab.security.unsafe.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum UnsafeExperiment {
    SQLI("sqli"),
    IDOR("idor"),
    MASS_ASSIGNMENT("mass-assignment"),
    PATH_TRAVERSAL("path-traversal");

    private final String slug;

    UnsafeExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static UnsafeExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Unsafe lab experiment", slug));
    }
}
