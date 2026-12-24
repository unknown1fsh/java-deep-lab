package com.javadeeplab.database.lifecycle.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult;
import com.javadeeplab.database.lifecycle.model.EntityLifecycleLabExperiment;
import com.javadeeplab.database.lifecycle.service.EntityLifecycleLabService;

/** JPA-01 (#114): HTTP adapter for the entity lifecycle lab. No login needed; every transaction is rolled back. */
@RestController
@RequestMapping("/api/v1/labs/database/lifecycle")
public class EntityLifecycleLabController {

    private final EntityLifecycleLabService service;

    public EntityLifecycleLabController(EntityLifecycleLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public EntityLifecycleLabResult run(@PathVariable String experiment) {
        return service.run(EntityLifecycleLabExperiment.fromSlug(experiment));
    }
}
