package com.javadeeplab.security.useradmin.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult;
import com.javadeeplab.security.useradmin.model.UserAdminExperiment;
import com.javadeeplab.security.useradmin.service.UserAdminLabService;

@RestController
@RequestMapping("/api/v1/labs/security/user-admin")
public class UserAdminLabController {
    private final UserAdminLabService service;

    public UserAdminLabController(UserAdminLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public UserAdminLabResult run(@PathVariable String experiment) {
        return service.run(UserAdminExperiment.fromSlug(experiment));
    }
}
