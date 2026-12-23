package com.javadeeplab.javacore.passbyvalue.service;

import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult;
import com.javadeeplab.javacore.passbyvalue.model.Experiment;

/** Runs a pass-by-value experiment in this JVM and records the caller's and the method's memory in the trace. */
public interface PassByValueService {

    PassByValueResult run(Experiment experiment);
}
