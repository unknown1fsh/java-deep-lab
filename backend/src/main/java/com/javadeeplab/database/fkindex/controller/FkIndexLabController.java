package com.javadeeplab.database.fkindex.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.fkindex.dto.FkIndexLabResult;
import com.javadeeplab.database.fkindex.model.FkIndexExperiment;
import com.javadeeplab.database.fkindex.service.FkIndexLabService;

/**
 * NEW-04 (#142): HTTP adapter for the foreign key index lab. No login needed; every experiment rolls its transaction
 * back before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/fk-index")
public class FkIndexLabController {

    private final FkIndexLabService service;

    public FkIndexLabController(FkIndexLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public FkIndexLabResult run(@PathVariable String experiment) {
        return service.run(FkIndexExperiment.fromSlug(experiment));
    }
}
