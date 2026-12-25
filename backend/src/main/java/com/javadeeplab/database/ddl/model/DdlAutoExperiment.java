package com.javadeeplab.database.ddl.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the ddl-auto lab, by URL slug. */
public enum DdlAutoExperiment {
    /** Generate the update DDL for a mapping that adds nickname; the script is never executed. */
    UPDATE_SCRIPT("update-script"),
    /** Generate the update DDL for a mapping that renames name to full_name (NOT NULL); update drops nothing. */
    RENAME_TRAP("rename-trap"),
    /** Apply the update DDL and a Flyway-style duplicate ALTER in one transaction, then roll everything back. */
    FLYWAY_CONFLICT("flyway-conflict"),
    /** Run Hibernate's schema validator for the missing nickname and for the longer name; neither is caught by validate for length. */
    VALIDATE("validate");

    private final String slug;

    DdlAutoExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static DdlAutoExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Ddl-auto experiment", slug));
    }
}
