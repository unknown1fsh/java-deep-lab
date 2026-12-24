package com.javadeeplab.collections.hashmap.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.collections.hashmap.dto.HashMapResult;
import com.javadeeplab.collections.hashmap.model.HashMapExperiment;
import com.javadeeplab.collections.hashmap.service.HashMapService;

/** CO-01 (#91): HTTP adapter for the HashMap internals lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/collections/hashmap")
public class HashMapController {

    private final HashMapService service;

    public HashMapController(HashMapService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public HashMapResult run(@PathVariable String experiment) {
        return service.run(HashMapExperiment.fromSlug(experiment));
    }
}
