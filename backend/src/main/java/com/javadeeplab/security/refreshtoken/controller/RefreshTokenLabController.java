package com.javadeeplab.security.refreshtoken.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult;
import com.javadeeplab.security.refreshtoken.model.RefreshTokenExperiment;
import com.javadeeplab.security.refreshtoken.service.RefreshTokenLabService;

@RestController
@RequestMapping("/api/v1/labs/security/refresh-token")
public class RefreshTokenLabController {

    private final RefreshTokenLabService service;

    public RefreshTokenLabController(RefreshTokenLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public RefreshTokenLabResult run(@PathVariable String experiment) {
        return service.run(RefreshTokenExperiment.fromSlug(experiment));
    }
}
