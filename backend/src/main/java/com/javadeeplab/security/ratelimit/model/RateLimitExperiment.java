package com.javadeeplab.security.ratelimit.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum RateLimitExperiment {
    LOCKOUT("lockout"),
    TOKEN_BUCKET("token-bucket"),
    DISTRIBUTED("distributed"),
    USER_ENUMERATION("user-enumeration");

    private final String slug;

    RateLimitExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static RateLimitExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Rate limiting experiment", slug));
    }
}
