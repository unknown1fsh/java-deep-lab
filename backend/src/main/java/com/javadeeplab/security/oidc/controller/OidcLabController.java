package com.javadeeplab.security.oidc.controller;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.oidc.dto.OidcLabResult;
import com.javadeeplab.security.oidc.model.OidcExperiment;
import com.javadeeplab.security.oidc.service.OidcLabService;

/** Exists only with the local Keycloak profile; the live demo has no such endpoint. */
@RestController
@RequestMapping("/api/v1/labs/security/oidc")
@ConditionalOnBooleanProperty("lab.keycloak.enabled")
public class OidcLabController {
    private final OidcLabService service;

    public OidcLabController(OidcLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public OidcLabResult run(@PathVariable String experiment) {
        return service.run(OidcExperiment.fromSlug(experiment));
    }
}
