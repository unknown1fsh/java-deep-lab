package com.javadeeplab.javacore.equality.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.javacore.equality.dto.EqualityResult;
import com.javadeeplab.javacore.equality.model.EqualityExperiment;
import com.javadeeplab.javacore.equality.service.EqualityService;

/** JC-04 (#88): HTTP adapter for the equals & hashCode lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/java-core/equality")
public class EqualityController {

    private final EqualityService service;

    public EqualityController(EqualityService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public EqualityResult run(@PathVariable String experiment) {
        return service.run(EqualityExperiment.fromSlug(experiment));
    }
}
