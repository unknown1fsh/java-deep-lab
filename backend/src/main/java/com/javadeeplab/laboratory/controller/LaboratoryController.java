package com.javadeeplab.laboratory.controller;

import java.util.List;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.javadeeplab.laboratory.model.LaboratoryCatalog;
import com.javadeeplab.laboratory.model.LaboratoryDefinition;
import com.javadeeplab.laboratory.model.SourceFile;
import com.javadeeplab.laboratory.service.LaboratoryService;
import com.javadeeplab.laboratory.service.SourceCodeService;
import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/v1")
@Tag(name = "Laboratories", description = "Lab kataloğu, lab içerikleri, reset ve kaynak kod")
public class LaboratoryController {

    private final LaboratoryService laboratoryService;
    private final SourceCodeService sourceCodeService;

    public LaboratoryController(LaboratoryService laboratoryService, SourceCodeService sourceCodeService) {
        this.laboratoryService = laboratoryService;
        this.sourceCodeService = sourceCodeService;
    }

    @Operation(summary = "Modül kataloğu ve gerçek implementasyon durumu (AVAILABLE / PARTIAL / PLANNED)")
    @GetMapping("/laboratories/catalog")
    public LaboratoryCatalog catalog() {
        return laboratoryService.catalog();
    }

    @Operation(summary = "Tüm lab tanımları")
    @GetMapping("/laboratories")
    public List<LaboratoryDefinition> laboratories() {
        return laboratoryService.laboratories();
    }

    @Operation(summary = "Lab tanımı: teori, senaryolar, mentor notları, mülakat soruları, challenge")
    @GetMapping("/laboratories/{id}")
    public LaboratoryDefinition laboratory(@PathVariable String id) {
        return laboratoryService.laboratory(id);
    }

    @Operation(summary = "Lab verisini seed durumuna döndür")
    @PostMapping("/laboratories/{id}/reset")
    @PreAuthorize("hasAnyRole('SUPER_ADMIN','ADMIN','MANAGER')")
    public LaboratoryResetHandler.ResetResult reset(@PathVariable String id) {
        return laboratoryService.reset(id);
    }

    @Operation(
            summary = "Uygulama sınıfının gerçek kaynak kodu (Source panel)",
            description = "Sadece com.javadeeplab paketindeki sınıflar; path değil, sınıf adı kabul edilir.")
    @GetMapping("/sources")
    public SourceFile source(@RequestParam String className) {
        return sourceCodeService.load(className);
    }
}
