package com.javadeeplab.jvm.memory.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.jvm.memory.dto.JvmMemoryResult;
import com.javadeeplab.jvm.memory.model.JvmMemoryExperiment;
import com.javadeeplab.jvm.memory.service.JvmMemoryService;

/** JVM-01 (#99): HTTP adapter for the isolated JVM OOM and GC lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/jvm/memory")
public class JvmMemoryController {

    private final JvmMemoryService service;

    public JvmMemoryController(JvmMemoryService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public JvmMemoryResult run(@PathVariable String experiment) {
        return service.run(JvmMemoryExperiment.fromSlug(experiment));
    }
}
