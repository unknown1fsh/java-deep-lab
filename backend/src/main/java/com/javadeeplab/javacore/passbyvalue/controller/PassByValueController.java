package com.javadeeplab.javacore.passbyvalue.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult;
import com.javadeeplab.javacore.passbyvalue.model.Experiment;
import com.javadeeplab.javacore.passbyvalue.service.PassByValueService;

/** JC-01 (#79): HTTP adapter for the pass-by-value lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/java-core/pass-by-value")
public class PassByValueController {

    private final PassByValueService service;

    public PassByValueController(PassByValueService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public PassByValueResult run(@PathVariable String experiment) {
        return service.run(Experiment.fromSlug(experiment));
    }
}
