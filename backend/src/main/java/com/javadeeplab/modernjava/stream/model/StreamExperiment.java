package com.javadeeplab.modernjava.stream.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the stream pipeline lab, by URL slug. */
public enum StreamExperiment {
    /** BREAK: a stream with no terminal operation runs no lambda at all. */
    LAZY_NO_TERMINAL("lazy-no-terminal"),
    /** HAPPY: each element travels down the whole chain before the next one starts. */
    VERTICAL_ORDER("vertical-order"),
    /** COMPARE: {@code limit(2)} stops the pipeline, so later elements are never touched. */
    SHORT_CIRCUIT_LIMIT("short-circuit-limit"),
    /** BREAK: {@code sorted()} buffers every element before the first map call. */
    SORTED_BARRIER("sorted-barrier"),
    /** COMPARE: {@code findFirst()} stops at element 4; {@code count()} pulls all 8 elements through the filter. */
    FIND_FIRST_VS_COUNT("find-first-vs-count");

    private final String slug;

    StreamExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static StreamExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Stream experiment", slug));
    }
}
