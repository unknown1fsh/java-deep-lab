package com.javadeeplab.security.oidc.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum OidcExperiment {
    DISCOVERY("discovery"),
    CLIENT_CREDENTIALS("client-credentials"),
    ROLE_MAPPING("role-mapping"),
    PKCE("pkce");

    private final String slug;

    OidcExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static OidcExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("OIDC lab experiment", slug));
    }
}
