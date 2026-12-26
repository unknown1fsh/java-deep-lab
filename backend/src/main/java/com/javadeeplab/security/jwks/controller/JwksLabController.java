package com.javadeeplab.security.jwks.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.model.JwksExperiment;
import com.javadeeplab.security.jwks.service.JwksLabService;

@RestController
@RequestMapping("/api/v1/labs/security/jwks")
public class JwksLabController {
    private final JwksLabService service;

    public JwksLabController(JwksLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public JwksLabResult run(@PathVariable String experiment) {
        return service.run(JwksExperiment.fromSlug(experiment));
    }
}
