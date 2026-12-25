package com.javadeeplab.database.plan.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult;
import com.javadeeplab.database.plan.model.ExecutionPlanExperiment;
import com.javadeeplab.database.plan.service.ExecutionPlanLabService;

/**
 * SQL-01 (#136): HTTP adapter for the execution plan lab. No login needed; every experiment rolls its index back
 * before returning.
 */
@RestController
@RequestMapping("/api/v1/labs/database/execution-plan")
public class ExecutionPlanLabController {

    private final ExecutionPlanLabService service;

    public ExecutionPlanLabController(ExecutionPlanLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public ExecutionPlanLabResult run(@PathVariable String experiment) {
        return service.run(ExecutionPlanExperiment.fromSlug(experiment));
    }
}
