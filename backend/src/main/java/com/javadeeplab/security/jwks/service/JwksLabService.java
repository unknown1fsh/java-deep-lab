package com.javadeeplab.security.jwks.service;

import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.model.JwksExperiment;

public interface JwksLabService {
    JwksLabResult run(JwksExperiment experiment);
}
