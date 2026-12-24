package com.javadeeplab.concurrency.race.service;

import com.javadeeplab.concurrency.race.dto.RaceResult;
import com.javadeeplab.concurrency.race.model.RaceExperiment;

/**
 * CC-01 (#101): runs real platform threads against a shared counter and records every step they take, so a race
 * condition and its fixes are observed in the thread timeline instead of simulated.
 */
public interface RaceService {

    RaceResult run(RaceExperiment experiment);
}
