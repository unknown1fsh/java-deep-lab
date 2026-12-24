package com.javadeeplab.springcore.beans.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.springcore.beans.dto.BeanGraphResult;
import com.javadeeplab.springcore.beans.model.BeanGraphExperiment;
import com.javadeeplab.springcore.beans.service.BeanGraphService;

/** SC-01 (#106): HTTP adapter for the bean dependency graph lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/spring-core/beans")
public class BeanGraphController {

    private final BeanGraphService service;

    public BeanGraphController(BeanGraphService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public BeanGraphResult run(@PathVariable String experiment) {
        return service.run(BeanGraphExperiment.fromSlug(experiment));
    }
}
