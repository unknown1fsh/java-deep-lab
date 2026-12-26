package com.javadeeplab.security.playground.service;

import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult;
import com.javadeeplab.security.playground.model.SecurityPlaygroundExperiment;

public interface SecurityPlaygroundLabService {
    SecurityPlaygroundLabResult run(SecurityPlaygroundExperiment experiment);
}
