package com.javadeeplab.security.playground.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum SecurityPlaygroundExperiment {
    JWT("jwt"),
    PASSWORD("password"),
    URL_MATCHING("url-matching"),
    CORS_CSRF("cors-csrf");

    private final String slug;

    SecurityPlaygroundExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static SecurityPlaygroundExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Security playground experiment", slug));
    }
}
