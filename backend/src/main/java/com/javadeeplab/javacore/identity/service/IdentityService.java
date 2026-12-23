package com.javadeeplab.javacore.identity.service;

import com.javadeeplab.javacore.identity.dto.IdentityResult;
import com.javadeeplab.javacore.identity.model.IdentityExperiment;

/** JC-02 (#84): compares two values with {@code ==} and {@code equals} in this JVM and traces both objects. */
public interface IdentityService {

    IdentityResult run(IdentityExperiment experiment);
}
