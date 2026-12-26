package com.javadeeplab.security.jwks.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum JwksExperiment {
    PUBLIC_KEY_SET("public-key-set"),
    ROTATION("rotation"),
    JWKS_CACHE("jwks-cache"),
    ALGORITHM_CONFUSION("algorithm-confusion");

    private final String slug;

    JwksExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static JwksExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("JWKS experiment", slug));
    }
}
