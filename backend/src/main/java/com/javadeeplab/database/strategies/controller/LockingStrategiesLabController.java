package com.javadeeplab.database.strategies.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult;
import com.javadeeplab.database.strategies.model.LockingStrategiesExperiment;
import com.javadeeplab.database.strategies.service.LockingStrategiesLabService;

/**
 * LK-03 (#132): HTTP adapter for the locking strategies lab. No login needed; every experiment deletes the row it
 * seeded before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/locking-strategies")
public class LockingStrategiesLabController {

    private final LockingStrategiesLabService service;

    public LockingStrategiesLabController(LockingStrategiesLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public LockingStrategiesLabResult run(@PathVariable String experiment) {
        return service.run(LockingStrategiesExperiment.fromSlug(experiment));
    }
}
