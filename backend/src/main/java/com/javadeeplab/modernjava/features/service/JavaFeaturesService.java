package com.javadeeplab.modernjava.features.service;

import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult;
import com.javadeeplab.modernjava.features.model.JavaFeaturesExperiment;

/**
 * MJ-02 (#97): runs a Java 21–25 experiment against the running JVM, using Java 21 syntax directly and probing
 * Java 22+ APIs by reflection.
 */
public interface JavaFeaturesService {

    JavaFeaturesResult run(JavaFeaturesExperiment experiment);
}
