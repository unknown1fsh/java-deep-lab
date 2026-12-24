package com.javadeeplab.springcore.aop.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.aop.dto.SelfInvocationResult;
import com.javadeeplab.springcore.aop.model.SelfInvocationExperiment;
import com.javadeeplab.springcore.aop.service.SelfInvocationService;

/** AOP-01 (#108): HTTP adapter for the self-invocation trap lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/spring-core/aop")
public class SelfInvocationController {

    private final SelfInvocationService service;

    public SelfInvocationController(SelfInvocationService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public SelfInvocationResult run(@PathVariable String experiment) {
        return service.run(SelfInvocationExperiment.fromSlug(experiment));
    }
}
