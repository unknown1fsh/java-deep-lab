package com.javadeeplab.publicdemo.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;
import com.javadeeplab.publicdemo.dto.RuntimeInfo;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Tells the frontend how this server runs, e.g. to hide the reset button in the public demo. */
@RestController
@RequestMapping("/api/v1/runtime")
@Tag(name = "Runtime", description = "Sunucunun çalışma modu")
public class RuntimeInfoController {

    private final RuntimeInfo info;

    public RuntimeInfoController(PublicDemoProperties properties) {
        this.info = properties.enabled()
                ? new RuntimeInfo(true, properties.dataResetInterval().toMinutes())
                : new RuntimeInfo(false, null);
    }

    @Operation(summary = "Çalışma modu (public demo, otomatik veri sıfırlama aralığı)")
    @GetMapping
    public RuntimeInfo runtime() {
        return info;
    }
}
