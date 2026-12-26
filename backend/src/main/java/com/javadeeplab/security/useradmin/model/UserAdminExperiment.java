package com.javadeeplab.security.useradmin.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum UserAdminExperiment {
    ASSIGN_ROLE("assign-role"),
    PRIVILEGE_ESCALATION("privilege-escalation"),
    LAST_ADMIN_GUARD("last-admin-guard"),
    SELF_LOCKOUT("self-lockout");

    private final String slug;

    UserAdminExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static UserAdminExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("User admin experiment", slug));
    }
}
