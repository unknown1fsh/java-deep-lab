package com.javadeeplab.identity.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.identity.dto.response.SecurityFilterChainResponse;
import com.javadeeplab.identity.service.SecurityIntrospectionService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1/security")
@Tag(name = "Security Introspection", description = "Çalışan uygulamanın gerçek Spring Security yapılandırması")
public class SecurityIntrospectionController {

    private final SecurityIntrospectionService introspectionService;

    public SecurityIntrospectionController(SecurityIntrospectionService introspectionService) {
        this.introspectionService = introspectionService;
    }

    @Operation(summary = "FilterChainProxy içindeki SecurityFilterChain'ler ve filtre sırası")
    @GetMapping("/filter-chain")
    public SecurityFilterChainResponse filterChain() {
        return introspectionService.describeFilterChains();
    }
}
