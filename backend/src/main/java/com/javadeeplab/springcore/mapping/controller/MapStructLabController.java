package com.javadeeplab.springcore.mapping.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.mapping.dto.MapStructLabResult;
import com.javadeeplab.springcore.mapping.model.MapStructLabExperiment;
import com.javadeeplab.springcore.mapping.service.MapStructLabService;

/** MAP-01 (#110): HTTP adapter for the MapStruct generated code lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/spring-core/mapping")
public class MapStructLabController {

    private final MapStructLabService service;

    public MapStructLabController(MapStructLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public MapStructLabResult run(@PathVariable String experiment) {
        return service.run(MapStructLabExperiment.fromSlug(experiment));
    }
}
