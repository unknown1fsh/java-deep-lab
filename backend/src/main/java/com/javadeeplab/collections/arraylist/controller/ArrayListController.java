package com.javadeeplab.collections.arraylist.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.collections.arraylist.dto.ArrayListResult;
import com.javadeeplab.collections.arraylist.model.ArrayListExperiment;
import com.javadeeplab.collections.arraylist.service.ArrayListService;

/** CO-02 (#93): HTTP adapter for the ArrayList capacity lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/collections/arraylist")
public class ArrayListController {

    private final ArrayListService service;

    public ArrayListController(ArrayListService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public ArrayListResult run(@PathVariable String experiment) {
        return service.run(ArrayListExperiment.fromSlug(experiment));
    }
}
