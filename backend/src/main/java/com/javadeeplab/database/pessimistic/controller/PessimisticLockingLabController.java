package com.javadeeplab.database.pessimistic.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult;
import com.javadeeplab.database.pessimistic.model.PessimisticLockingExperiment;
import com.javadeeplab.database.pessimistic.service.PessimisticLockingLabService;

/**
 * LK-02 (#128): HTTP adapter for the pessimistic locking lab. No login needed; every experiment deletes the five rows
 * it seeded before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/pessimistic-locking")
public class PessimisticLockingLabController {

    private final PessimisticLockingLabService service;

    public PessimisticLockingLabController(PessimisticLockingLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public PessimisticLockingLabResult run(@PathVariable String experiment) {
        return service.run(PessimisticLockingExperiment.fromSlug(experiment));
    }
}
