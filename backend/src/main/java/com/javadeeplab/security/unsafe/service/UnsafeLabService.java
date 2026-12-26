package com.javadeeplab.security.unsafe.service;

import com.javadeeplab.security.unsafe.dto.UnsafeLabResult;
import com.javadeeplab.security.unsafe.model.UnsafeExperiment;

public interface UnsafeLabService {
    UnsafeLabResult run(UnsafeExperiment experiment);
}
