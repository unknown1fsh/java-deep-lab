package com.javadeeplab.jvm.memory.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the JVM & Memory lab, by URL slug. */
public enum JvmMemoryExperiment {
    /** BREAK: retain 1 MB arrays in a list until the child JVM's 64 MB heap throws OutOfMemoryError. */
    HEAP_OOM("heap-oom", "leak"),
    /** FIX: allocate the same 256 MB but keep only four arrays, so the GC reclaims the rest and the child survives. */
    NO_LEAK("no-leak", "no-leak"),
    /** LEARN: read the child's unified GC log to count Young and Full pauses and total pause time. */
    GC_LOG("gc-log", "gc-log");

    private final String slug;
    private final String workerMode;

    JvmMemoryExperiment(String slug, String workerMode) {
        this.slug = slug;
        this.workerMode = workerMode;
    }

    public String slug() {
        return slug;
    }

    /** The {@code args[0]} of {@link com.javadeeplab.jvm.memory.service.impl.MemoryWorker} this experiment runs. */
    public String workerMode() {
        return workerMode;
    }

    public static JvmMemoryExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("JVM memory experiment", slug));
    }
}
