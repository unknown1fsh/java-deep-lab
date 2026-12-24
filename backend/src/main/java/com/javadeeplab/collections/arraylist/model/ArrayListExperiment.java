package com.javadeeplab.collections.arraylist.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the ArrayList capacity lab, by URL slug. */
public enum ArrayListExperiment {
    /** BREAK: 100 adds to new ArrayList<>() grow 10, 15, 22, 33, 49, 73, 109 and copy 202 elements. */
    DEFAULT_GROWTH("default-growth"),
    /** COMPARE: new ArrayList<>(0) grows one step at a time: 1, 2, 3, 4, 6, 9, 13. */
    ZERO_CAPACITY("zero-capacity"),
    /** FIX: new ArrayList<>(100) fits 100 adds with no growth and no copy. */
    PRESIZED("presized"),
    /** FIX: ensureCapacity(100) on a default list allocates 100 once before the first add. */
    ENSURE_CAPACITY("ensure-capacity"),
    /** COMPARE: removing 90 elements keeps capacity 109; trimToSize() shrinks it to 10 and copies 10. */
    TRIM_TO_SIZE("trim-to-size");

    private final String slug;

    ArrayListExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static ArrayListExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ArrayList experiment", slug));
    }
}
