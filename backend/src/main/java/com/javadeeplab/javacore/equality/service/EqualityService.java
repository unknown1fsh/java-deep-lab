package com.javadeeplab.javacore.equality.service;

import com.javadeeplab.javacore.equality.dto.EqualityResult;
import com.javadeeplab.javacore.equality.model.EqualityExperiment;

/** JC-04 (#88): runs an equals/hashCode experiment in this JVM and traces each result. */
public interface EqualityService {

    EqualityResult run(EqualityExperiment experiment);
}
