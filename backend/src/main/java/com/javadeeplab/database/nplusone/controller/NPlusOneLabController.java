package com.javadeeplab.database.nplusone.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult;
import com.javadeeplab.database.nplusone.model.NPlusOneLabExperiment;
import com.javadeeplab.database.nplusone.service.NPlusOneLabService;

/** JPA-02 (#116): HTTP adapter for the N+1 query lab. No login needed; every experiment is read-only. */
@RestController
@RequestMapping("/api/v1/labs/database/n-plus-one")
public class NPlusOneLabController {

    private final NPlusOneLabService service;

    public NPlusOneLabController(NPlusOneLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public NPlusOneLabResult run(@PathVariable String experiment) {
        return service.run(NPlusOneLabExperiment.fromSlug(experiment));
    }
}
