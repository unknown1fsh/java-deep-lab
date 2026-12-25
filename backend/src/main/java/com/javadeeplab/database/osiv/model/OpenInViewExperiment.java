package com.javadeeplab.database.osiv.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the open-in-view lab, by URL slug. */
public enum OpenInViewExperiment {
    /** BREAK: OSIV off, so touching the lazy lines after the transaction throws LazyInitializationException. */
    OSIV_OFF("osiv-off"),
    /** COMPARE: OSIV on keeps the EntityManager open, so the same view code runs one hidden SELECT. */
    OSIV_ON("osiv-on"),
    /** COMPARE: OSIV on with ten orders hides a lazy N+1: the view runs one SELECT per order. */
    OSIV_ON_LIST("osiv-on-list"),
    /** FIX: OSIV off with JOIN FETCH in the service, so the view reads the lines with no SQL at all. */
    FETCH_JOIN("fetch-join");

    private final String slug;

    OpenInViewExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static OpenInViewExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Open-in-view experiment", slug));
    }
}
