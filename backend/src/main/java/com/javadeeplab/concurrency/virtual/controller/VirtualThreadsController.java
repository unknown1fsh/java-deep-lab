package com.javadeeplab.concurrency.virtual.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.concurrency.virtual.dto.VirtualThreadsResult;
import com.javadeeplab.concurrency.virtual.model.VirtualThreadsExperiment;
import com.javadeeplab.concurrency.virtual.service.VirtualThreadsService;

/** CC-02 (#103): HTTP adapter for the virtual vs platform threads lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/concurrency/virtual")
public class VirtualThreadsController {

    private final VirtualThreadsService service;

    public VirtualThreadsController(VirtualThreadsService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public VirtualThreadsResult run(@PathVariable String experiment) {
        return service.run(VirtualThreadsExperiment.fromSlug(experiment));
    }
}
