package com.javadeeplab.jvm.memory.service;

import com.javadeeplab.jvm.memory.dto.JvmMemoryResult;
import com.javadeeplab.jvm.memory.model.JvmMemoryExperiment;

/**
 * JVM-01 (#99): runs an experiment in an isolated child JVM with a 64 MB heap, so a real out-of-memory error or a
 * real garbage collection can be observed without putting the host application at risk.
 */
public interface JvmMemoryService {

    JvmMemoryResult run(JvmMemoryExperiment experiment);
}
