package com.javadeeplab.security.unsafe.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.unsafe.dto.UnsafeLabResult;
import com.javadeeplab.security.unsafe.model.UnsafeExperiment;
import com.javadeeplab.security.unsafe.service.UnsafeLabService;

/** Exists only with the isolated unsafe-lab profile; the live demo has no such endpoint. */
@RestController
@RequestMapping("/api/v1/labs/security/unsafe")
@ConditionalOnBooleanProperty("lab.unsafe-lab.enabled")
public class UnsafeLabController {
    private final UnsafeLabService service;

    public UnsafeLabController(UnsafeLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public UnsafeLabResult run(@PathVariable String experiment) {
        return service.run(UnsafeExperiment.fromSlug(experiment));
    }
}
