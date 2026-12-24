package com.javadeeplab.javacore.money.controller;

import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.javacore.money.dto.MoneyResult;
import com.javadeeplab.javacore.money.model.MoneyExperiment;
import com.javadeeplab.javacore.money.service.MoneyService;

/** JC-03 (#86): HTTP adapter for the BigDecimal money lab. No login needed; nothing is stored. */
@RestController
@RequestMapping("/api/v1/labs/java-core/money")
public class MoneyController {

    private final MoneyService service;

    public MoneyController(MoneyService service) {
        this.service = service;
    }

    @PostMapping("/{experiment}")
    public MoneyResult run(@PathVariable String experiment) {
        return service.run(MoneyExperiment.fromSlug(experiment));
    }
}
