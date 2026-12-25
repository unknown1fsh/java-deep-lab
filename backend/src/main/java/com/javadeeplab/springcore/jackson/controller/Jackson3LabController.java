package com.javadeeplab.springcore.jackson.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult;
import com.javadeeplab.springcore.jackson.model.Jackson3LabExperiment;
import com.javadeeplab.springcore.jackson.service.Jackson3LabService;

/** JKS-01 (#144): HTTP adapter for the Jackson 3 defaults lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/spring-core/jackson")
public class Jackson3LabController {

    private final Jackson3LabService service;

    public Jackson3LabController(Jackson3LabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public Jackson3LabResult run(@PathVariable String experiment) {
        return service.run(Jackson3LabExperiment.fromSlug(experiment));
    }
}
