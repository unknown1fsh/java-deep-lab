package com.javadeeplab.database.propagation.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult;
import com.javadeeplab.database.propagation.model.TransactionPropagationExperiment;
import com.javadeeplab.database.propagation.service.TransactionPropagationLabService;

/**
 * TX-01 (#120): HTTP adapter for the transaction propagation lab. No login needed; every experiment cleans up the
 * rows it wrote before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/propagation")
public class TransactionPropagationLabController {

    private final TransactionPropagationLabService service;

    public TransactionPropagationLabController(TransactionPropagationLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public TransactionPropagationLabResult run(@PathVariable String experiment) {
        return service.run(TransactionPropagationExperiment.fromSlug(experiment));
    }
}
