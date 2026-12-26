package com.javadeeplab.background.scheduling.service;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult;
import com.javadeeplab.background.scheduling.model.SchedulingExperiment;

public interface SchedulingLabService {
    SchedulingLabResult run(SchedulingExperiment experiment);
}
