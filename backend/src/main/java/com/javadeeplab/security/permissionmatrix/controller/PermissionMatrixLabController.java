package com.javadeeplab.security.permissionmatrix.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult;
import com.javadeeplab.security.permissionmatrix.model.PermissionMatrixExperiment;
import com.javadeeplab.security.permissionmatrix.service.PermissionMatrixLabService;

@RestController
@RequestMapping("/api/v1/labs/security/permission-matrix")
public class PermissionMatrixLabController {

    private final PermissionMatrixLabService service;

    public PermissionMatrixLabController(PermissionMatrixLabService service) {
        this.service = service;
    }

    @GetMapping("/{experiment}")
    public PermissionMatrixLabResult run(@PathVariable String experiment) {
        return service.run(PermissionMatrixExperiment.fromSlug(experiment));
    }
}
