package com.javadeeplab.database.ddl.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.ddl.dto.DdlAutoLabResult;
import com.javadeeplab.database.ddl.model.DdlAutoExperiment;
import com.javadeeplab.database.ddl.service.DdlAutoLabService;

/** NEW-03 (#140): HTTP adapter for the ddl-auto lab. No login needed; no DDL is ever committed. */
@RestController
@RequestMapping("/api/v1/labs/database/ddl-auto")
public class DdlAutoLabController {

    private final DdlAutoLabService service;

    public DdlAutoLabController(DdlAutoLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public DdlAutoLabResult run(@PathVariable String experiment) {
        return service.run(DdlAutoExperiment.fromSlug(experiment));
    }
}
