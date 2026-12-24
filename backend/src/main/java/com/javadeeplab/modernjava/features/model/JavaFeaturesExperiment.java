package com.javadeeplab.modernjava.features.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the Java 21–25 features lab, by URL slug. */
public enum JavaFeaturesExperiment {
    /** COMPARE: Runtime.version() and which of the Java 21, 24 and 25 APIs exist in the running JVM. */
    RUNTIME_VERSION("runtime-version"),
    /** HAPPY: a sealed interface, records and a switch with record deconstruction patterns and a when guard. */
    PATTERN_MATCHING("pattern-matching"),
    /** COMPARE: getFirst/getLast/reversed/addFirst on List, LinkedHashSet and LinkedHashMap against the pre-21 way. */
    SEQUENCED_COLLECTIONS("sequenced-collections"),
    /** HAPPY: Gatherers.windowFixed(3) through Stream.gather(...) when the JVM is Java 24 or newer. */
    STREAM_GATHERERS("stream-gatherers"),
    /** HAPPY: ScopedValue.where(key, "alice").run(...) when the JVM is Java 25 or newer. */
    SCOPED_VALUES("scoped-values");

    private final String slug;

    JavaFeaturesExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static JavaFeaturesExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Java features experiment", slug));
    }
}
