package com.javadeeplab.modernjava.features.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.modernjava.features.dto.JavaFeaturesResult;
import com.javadeeplab.modernjava.features.model.JavaFeaturesExperiment;
import com.javadeeplab.modernjava.features.service.JavaFeaturesService;

/** MJ-02 (#97): HTTP adapter for the version-aware Java 21–25 features lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/modern-java/features")
public class JavaFeaturesController {

    private final JavaFeaturesService service;

    public JavaFeaturesController(JavaFeaturesService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public JavaFeaturesResult run(@PathVariable String experiment) {
        return service.run(JavaFeaturesExperiment.fromSlug(experiment));
    }
}
