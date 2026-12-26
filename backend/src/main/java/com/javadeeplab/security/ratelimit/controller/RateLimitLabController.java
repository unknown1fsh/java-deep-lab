package com.javadeeplab.security.ratelimit.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult;
import com.javadeeplab.security.ratelimit.model.RateLimitExperiment;
import com.javadeeplab.security.ratelimit.service.RateLimitLabService;

@RestController
@RequestMapping("/api/v1/labs/security/rate-limit")
public class RateLimitLabController {
    private final RateLimitLabService service;

    public RateLimitLabController(RateLimitLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public RateLimitLabResult run(@PathVariable String experiment) {
        return service.run(RateLimitExperiment.fromSlug(experiment));
    }
}
