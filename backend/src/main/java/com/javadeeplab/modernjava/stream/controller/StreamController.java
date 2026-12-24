package com.javadeeplab.modernjava.stream.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.modernjava.stream.dto.StreamResult;
import com.javadeeplab.modernjava.stream.model.StreamExperiment;
import com.javadeeplab.modernjava.stream.service.StreamService;

/** MJ-01 (#95): HTTP adapter for the stream pipeline lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/modern-java/stream")
public class StreamController {

    private final StreamService service;

    public StreamController(StreamService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public StreamResult run(@PathVariable String experiment) {
        return service.run(StreamExperiment.fromSlug(experiment));
    }
}
