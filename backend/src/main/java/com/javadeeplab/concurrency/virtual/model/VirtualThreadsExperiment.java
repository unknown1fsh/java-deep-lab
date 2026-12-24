package com.javadeeplab.concurrency.virtual.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the virtual vs platform threads lab, by URL slug. */
public enum VirtualThreadsExperiment {
    /** COMPARE: 2 000 tasks each sleep 50 ms on virtual threads and on a fixed pool of 100 platform threads. */
    BLOCKING_TASKS("blocking-tasks"),
    /** LEARN: 200 virtual threads sleep briefly and report which carrier platform thread they are mounted on. */
    CARRIER_THREADS("carrier-threads"),
    /** BREAK: the same CPU-bound loop on virtual threads and on a platform pool of {@code availableProcessors}. */
    CPU_BOUND("cpu-bound"),
    /** OBSERVE: virtual threads sleeping inside {@code synchronized}; pins the carrier on JDK 21–23, not on JDK 24+. */
    SYNCHRONIZED_PINNING("synchronized-pinning");

    private final String slug;

    VirtualThreadsExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static VirtualThreadsExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Virtual threads experiment", slug));
    }
}
