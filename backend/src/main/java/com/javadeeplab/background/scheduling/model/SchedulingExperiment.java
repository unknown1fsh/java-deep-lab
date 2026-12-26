package com.javadeeplab.background.scheduling.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

public enum SchedulingExperiment {
    REGISTRY("registry"),
    CRON("cron"),
    RATE_VS_DELAY("rate-vs-delay"),
    THREAD_POOL("thread-pool"),
    FAILURE("failure"),
    SINGLE_RUNNER("single-runner");

    private final String slug;

    SchedulingExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static SchedulingExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Scheduling experiment", slug));
    }
}
