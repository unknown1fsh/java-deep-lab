package com.javadeeplab.security.playground.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult;
import com.javadeeplab.security.playground.model.SecurityPlaygroundExperiment;
import com.javadeeplab.security.playground.service.SecurityPlaygroundLabService;

@RestController
@RequestMapping("/api/v1/labs/security/playground")
public class SecurityPlaygroundLabController {
    private final SecurityPlaygroundLabService service;

    public SecurityPlaygroundLabController(SecurityPlaygroundLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public SecurityPlaygroundLabResult run(@PathVariable String experiment) {
        return service.run(SecurityPlaygroundExperiment.fromSlug(experiment));
    }
}
