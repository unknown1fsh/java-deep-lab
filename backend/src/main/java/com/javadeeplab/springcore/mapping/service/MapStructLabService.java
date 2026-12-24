package com.javadeeplab.springcore.mapping.service;

import com.javadeeplab.springcore.mapping.dto.MapStructLabResult;
import com.javadeeplab.springcore.mapping.model.MapStructLabExperiment;

/**
 * MAP-01 (#110): runs the real MapStruct-generated {@code ProductMapperImpl} on fresh transient objects so the plain
 * generated class and the {@code if} statements MapStruct writes for null handling are observed instead of simulated.
 */
public interface MapStructLabService {

    MapStructLabResult run(MapStructLabExperiment experiment);
}
