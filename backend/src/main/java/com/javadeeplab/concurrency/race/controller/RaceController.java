package com.javadeeplab.concurrency.race.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.concurrency.race.dto.RaceResult;
import com.javadeeplab.concurrency.race.model.RaceExperiment;
import com.javadeeplab.concurrency.race.service.RaceService;

/** CC-01 (#101): HTTP adapter for the thread timeline and race condition lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/concurrency/race")
public class RaceController {

    private final RaceService service;

    public RaceController(RaceService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public RaceResult run(@PathVariable String experiment) {
        return service.run(RaceExperiment.fromSlug(experiment));
    }
}
