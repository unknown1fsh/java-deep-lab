package com.javadeeplab.database.optimistic.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult;
import com.javadeeplab.database.optimistic.model.OptimisticLockingExperiment;
import com.javadeeplab.database.optimistic.service.OptimisticLockingLabService;

/**
 * LK-01 (#126): HTTP adapter for the optimistic locking lab. No login needed; every experiment deletes the row it
 * seeded before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/optimistic-locking")
public class OptimisticLockingLabController {

    private final OptimisticLockingLabService service;

    public OptimisticLockingLabController(OptimisticLockingLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public OptimisticLockingLabResult run(@PathVariable String experiment) {
        return service.run(OptimisticLockingExperiment.fromSlug(experiment));
    }
}
