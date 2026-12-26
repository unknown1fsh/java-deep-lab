package com.javadeeplab.security.ratelimit.service;

import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult;
import com.javadeeplab.security.ratelimit.model.RateLimitExperiment;

public interface RateLimitLabService {
    RateLimitLabResult run(RateLimitExperiment experiment);
}
