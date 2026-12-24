package com.javadeeplab.springcore.beans.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the bean dependency graph lab, by URL slug. */
public enum BeanGraphExperiment {
    /** OBSERVED: the real running ApplicationContext read as a dependency graph. */
    APPLICATION_GRAPH("application-graph"),
    /** OBSERVED: singleton, prototype and the frozen prototype inside a fresh child context. */
    BEAN_SCOPES("bean-scopes"),
    /** OBSERVED: a constructor cycle fails to start; {@code @Lazy} on one side breaks it. */
    CIRCULAR_DEPENDENCY("circular-dependency");

    private final String slug;

    BeanGraphExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static BeanGraphExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Bean graph experiment", slug));
    }
}
