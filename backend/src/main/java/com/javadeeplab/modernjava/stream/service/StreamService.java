package com.javadeeplab.modernjava.stream.service;

import com.javadeeplab.modernjava.stream.dto.StreamResult;
import com.javadeeplab.modernjava.stream.model.StreamExperiment;

/** MJ-01 (#95): runs a real Java Stream pipeline and records every call its stage lambdas receive. */
public interface StreamService {

    StreamResult run(StreamExperiment experiment);
}
