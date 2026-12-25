package com.javadeeplab.database.isolation.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult;
import com.javadeeplab.database.isolation.model.TransactionIsolationExperiment;
import com.javadeeplab.database.isolation.service.TransactionIsolationLabService;

/**
 * TX-02 (#122): HTTP adapter for the transaction isolation lab. No login needed; every experiment deletes the rows it
 * seeded before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/isolation")
public class TransactionIsolationLabController {

    private final TransactionIsolationLabService service;

    public TransactionIsolationLabController(TransactionIsolationLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public TransactionIsolationLabResult run(@PathVariable String experiment) {
        return service.run(TransactionIsolationExperiment.fromSlug(experiment));
    }
}
