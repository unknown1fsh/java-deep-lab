package com.javadeeplab.security.refreshtoken.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum RefreshTokenExperiment {
    ROTATION("rotation"),
    REUSE_DETECTION("reuse-detection"),
    EXPIRED("expired"),
    CONCURRENT_ROTATION("concurrent-rotation");

    private final String slug;

    RefreshTokenExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static RefreshTokenExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Refresh token experiment", slug));
    }
}
