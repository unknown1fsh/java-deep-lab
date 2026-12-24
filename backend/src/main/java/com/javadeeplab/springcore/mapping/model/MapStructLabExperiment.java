package com.javadeeplab.springcore.mapping.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the MapStruct generated code lab, by URL slug. */
public enum MapStructLabExperiment {
    /** OBSERVED: the mapper bean is the plain ProductMapperImpl class MapStruct generated at compile time. */
    GENERATED_IMPLEMENTATION("generated-implementation"),
    /** OBSERVED: updateEntity copies a null description over the entity, patchEntity leaves the old value. */
    UPDATE_VS_PATCH("update-vs-patch"),
    /** OBSERVED: ignored targets keep their value and a null status from the request defaults to DRAFT. */
    IGNORED_TARGETS("ignored-targets");

    private final String slug;

    MapStructLabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static MapStructLabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MapStruct experiment", slug));
    }
}
