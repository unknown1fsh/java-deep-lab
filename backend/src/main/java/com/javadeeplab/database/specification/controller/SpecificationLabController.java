package com.javadeeplab.database.specification.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.specification.dto.SpecificationLabResult;
import com.javadeeplab.database.specification.model.SpecificationLabExperiment;
import com.javadeeplab.database.specification.service.SpecificationLabService;

/** SPEC-01 (#118): HTTP adapter for the Dynamic Query Builder lab. No login needed; every experiment is read-only. */
@RestController
@RequestMapping("/api/v1/labs/database/specifications")
public class SpecificationLabController {

    private final SpecificationLabService service;

    public SpecificationLabController(SpecificationLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public SpecificationLabResult run(@PathVariable String experiment) {
        return service.run(SpecificationLabExperiment.fromSlug(experiment));
    }
}
