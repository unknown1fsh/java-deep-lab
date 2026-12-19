package com.javadeeplab.laboratory.service.impl;

import java.io.IOException;
import java.io.InputStream;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Service;

import com.javadeeplab.laboratory.model.LaboratoryCatalog;
import com.javadeeplab.laboratory.model.LaboratoryDefinition;
import com.javadeeplab.laboratory.service.LaboratoryService;
import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;

import tools.jackson.databind.ObjectMapper;

/**
 * Loads and validates laboratory content once at startup (fail fast on broken content).
 */
@Service
public class LaboratoryServiceImpl implements LaboratoryService {

    private static final String CATALOG = "classpath:laboratories/catalog.json";
    private static final String LABS = "classpath:laboratories/labs/*.json";

    private final LaboratoryCatalog catalog;
    private final Map<String, LaboratoryDefinition> laboratories;
    private final Map<String, LaboratoryResetHandler> resetHandlers;

    public LaboratoryServiceImpl(ObjectMapper objectMapper, List<LaboratoryResetHandler> resetHandlers)
            throws IOException {
        PathMatchingResourcePatternResolver resolver = new PathMatchingResourcePatternResolver();
        try (InputStream in = resolver.getResource(CATALOG).getInputStream()) {
            this.catalog = objectMapper.readValue(in, LaboratoryCatalog.class);
        }
        Map<String, LaboratoryDefinition> loaded = new LinkedHashMap<>();
        for (Resource resource : resolver.getResources(LABS)) {
            try (InputStream in = resource.getInputStream()) {
                LaboratoryDefinition lab = objectMapper.readValue(in, LaboratoryDefinition.class);
                validate(lab, resource.getFilename());
                if (loaded.putIfAbsent(lab.id(), lab) != null) {
                    throw new IllegalStateException("Duplicate laboratory id: " + lab.id());
                }
            }
        }
        this.laboratories = Map.copyOf(loaded);
        this.resetHandlers = resetHandlers.stream()
                .collect(Collectors.toUnmodifiableMap(LaboratoryResetHandler::laboratoryId, Function.identity()));
        validateCatalogReferences();
    }

    @Override
    public LaboratoryCatalog catalog() {
        return catalog;
    }

    @Override
    public List<LaboratoryDefinition> laboratories() {
        return laboratories.values().stream()
                .sorted(Comparator.comparing(LaboratoryDefinition::id))
                .toList();
    }

    @Override
    public LaboratoryDefinition laboratory(String id) {
        LaboratoryDefinition lab = laboratories.get(id);
        if (lab == null) {
            throw new ResourceNotFoundException("Laboratory", id);
        }
        return lab;
    }

    @Override
    public LaboratoryResetHandler.ResetResult reset(String id) {
        laboratory(id);
        LaboratoryResetHandler handler = resetHandlers.get(id);
        if (handler == null) {
            throw new BusinessException(
                    ErrorCode.LABORATORY_NOT_RESETTABLE, "Laboratory " + id + " has no reset handler");
        }
        return handler.reset();
    }

    private static void validate(LaboratoryDefinition lab, String file) {
        if (lab.id() == null || lab.title() == null || lab.scenarios() == null) {
            throw new IllegalStateException("Laboratory file " + file + " must define id, title and scenarios");
        }
        Set<String> scenarioIds = new HashSet<>();
        for (LaboratoryDefinition.Scenario scenario : lab.scenarios()) {
            if (!scenarioIds.add(scenario.id())) {
                throw new IllegalStateException("Duplicate scenario id " + scenario.id() + " in " + file);
            }
            if (scenario.steps() == null || scenario.steps().isEmpty()) {
                throw new IllegalStateException("Scenario " + scenario.id() + " in " + file + " has no steps");
            }
        }
    }

    private void validateCatalogReferences() {
        catalog.groups()
                .forEach(group -> group.modules().forEach(module -> {
                    if (module.laboratoryIds() == null) {
                        return;
                    }
                    module.laboratoryIds().forEach(labId -> {
                        if (!laboratories.containsKey(labId)) {
                            throw new IllegalStateException(
                                    "Catalog module " + module.id() + " references unknown lab " + labId);
                        }
                    });
                }));
    }
}
