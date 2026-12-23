package com.javadeeplab.javacore.identity.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.javacore.identity.dto.IdentityResult;
import com.javadeeplab.javacore.identity.model.IdentityExperiment;
import com.javadeeplab.javacore.identity.service.IdentityService;

/** JC-02 (#84): HTTP adapter for the String pool and Integer cache lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/java-core/identity")
public class IdentityController {

    private final IdentityService service;

    public IdentityController(IdentityService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public IdentityResult run(@PathVariable String experiment) {
        return service.run(IdentityExperiment.fromSlug(experiment));
    }
}
