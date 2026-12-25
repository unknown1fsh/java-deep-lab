package com.javadeeplab.database.deadlock.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.deadlock.dto.DeadlockLabResult;
import com.javadeeplab.database.deadlock.model.DeadlockExperiment;
import com.javadeeplab.database.deadlock.service.DeadlockLabService;

/**
 * DB-01 (#134): HTTP adapter for the deadlock lab. No login needed; every experiment deletes the rows it seeded
 * before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/deadlock")
public class DeadlockLabController {

    private final DeadlockLabService service;

    public DeadlockLabController(DeadlockLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public DeadlockLabResult run(@PathVariable String experiment) {
        return service.run(DeadlockExperiment.fromSlug(experiment));
    }
}
