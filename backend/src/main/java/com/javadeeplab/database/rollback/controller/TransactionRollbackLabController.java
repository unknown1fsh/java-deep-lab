package com.javadeeplab.database.rollback.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult;
import com.javadeeplab.database.rollback.model.TransactionRollbackExperiment;
import com.javadeeplab.database.rollback.service.TransactionRollbackLabService;

/**
 * TX-03 (#124): HTTP adapter for the transaction rollback lab. No login needed; every experiment cleans up the rows it
 * wrote before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/rollback")
public class TransactionRollbackLabController {

    private final TransactionRollbackLabService service;

    public TransactionRollbackLabController(TransactionRollbackLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public TransactionRollbackLabResult run(@PathVariable String experiment) {
        return service.run(TransactionRollbackExperiment.fromSlug(experiment));
    }
}
