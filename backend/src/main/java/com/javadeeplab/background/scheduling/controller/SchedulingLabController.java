package com.javadeeplab.background.scheduling.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult;
import com.javadeeplab.background.scheduling.model.SchedulingExperiment;
import com.javadeeplab.background.scheduling.service.SchedulingLabService;

@RestController
@RequestMapping("/api/v1/labs/scheduling")
public class SchedulingLabController {
    private final SchedulingLabService service;

    public SchedulingLabController(SchedulingLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public SchedulingLabResult run(@PathVariable String experiment) {
        return service.run(SchedulingExperiment.fromSlug(experiment));
    }
}
