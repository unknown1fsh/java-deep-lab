package com.javadeeplab.collections.hashmap.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the HashMap internals lab, by URL slug. */
public enum HashMapExperiment {
    /** COMPARE: spread and mask pick a bucket for every key. */
    INDEX_MATH("index-math"),
    /** BREAK: strings with equal hash codes share one bucket and form a chain. */
    COLLISION("collision"),
    /** BREAK: the 13th key crosses the load factor and doubles the table from 16 to 32. */
    RESIZE("resize"),
    /** FIX: HashMap.newHashMap(13) starts at capacity 32, so no resize is needed. */
    PRESIZED("presized");

    private final String slug;

    HashMapExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static HashMapExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("HashMap experiment", slug));
    }
}
