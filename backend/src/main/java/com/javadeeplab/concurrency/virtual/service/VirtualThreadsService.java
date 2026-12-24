package com.javadeeplab.concurrency.virtual.service;

import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult;
import com.javadeeplab.concurrency.virtual.model.VirtualThreadsExperiment;

/**
 * CC-02 (#103): runs the same work on virtual threads and on a bounded platform-thread pool in this JVM and measures
 * the real wall time of both, so the difference is observed instead of simulated.
 */
public interface VirtualThreadsService {

    VirtualThreadsResult run(VirtualThreadsExperiment experiment);
}
