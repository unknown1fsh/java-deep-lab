package com.javadeeplab.security.permissionmatrix.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum PermissionMatrixExperiment {
    ROLE_PERMISSIONS("role-permissions"),
    ENDPOINT_ACCESS("endpoint-access"),
    ROLE_VS_AUTHORITY("role-vs-authority");

    private final String slug;

    PermissionMatrixExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static PermissionMatrixExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Permission matrix experiment", slug));
    }
}
