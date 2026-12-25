package com.javadeeplab.springcore.jackson.service;

import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult;
import com.javadeeplab.springcore.jackson.model.Jackson3LabExperiment;

/** Runs one Jackson 3 defaults experiment and returns the checked facts. */
public interface Jackson3LabService {

    Jackson3LabResult run(Jackson3LabExperiment experiment);
}
