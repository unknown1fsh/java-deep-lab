package com.javadeeplab.springcore.validation.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.validation.dto.CustomValidationLabResult;
import com.javadeeplab.springcore.validation.model.CustomValidationLabExperiment;
import com.javadeeplab.springcore.validation.service.CustomValidationLabService;

/** VAL-01 (#112): HTTP adapter for the custom validation lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/spring-core/validation")
public class CustomValidationLabController {

    private final CustomValidationLabService service;

    public CustomValidationLabController(CustomValidationLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public CustomValidationLabResult run(@PathVariable String experiment) {
        return service.run(CustomValidationLabExperiment.fromSlug(experiment));
    }
}
