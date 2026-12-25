package com.javadeeplab.database.osiv.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.database.osiv.dto.OpenInViewLabResult;
import com.javadeeplab.database.osiv.model.OpenInViewExperiment;
import com.javadeeplab.database.osiv.service.OpenInViewLabService;

/** NEW-02 (#138): HTTP adapter for the open-in-view lab. No login needed; every experiment is read-only. */
@RestController
@RequestMapping("/api/v1/labs/database/open-in-view")
public class OpenInViewLabController {

    private final OpenInViewLabService service;

    public OpenInViewLabController(OpenInViewLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public OpenInViewLabResult run(@PathVariable String experiment) {
        return service.run(OpenInViewExperiment.fromSlug(experiment));
    }
}
