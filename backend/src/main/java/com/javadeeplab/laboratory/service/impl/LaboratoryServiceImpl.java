package com.javadeeplab.laboratory.service.impl;

import java.io.IOException;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Service;

import com.javadeeplab.laboratory.model.LaboratoryCatalog;
import com.javadeeplab.laboratory.model.LaboratoryDefinition;
import com.javadeeplab.laboratory.service.LaboratoryService;
import com.javadeeplab.laboratory.spi.LaboratoryResetHandler;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.shared.i18n.RequestLocaleResolver;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * Loads and validates laboratory content once at startup (fail fast on broken content).
 */
@Service
public class LaboratoryServiceImpl implements LaboratoryService {

    private static final String CATALOG = "classpath:laboratories/catalog.json";
    private static final String LABS = "classpath:laboratories/labs/*.json";

    private final LaboratoryCatalog catalog;
    private final LaboratoryCatalog turkishCatalog;
    private final Map<String, LaboratoryDefinition> turkishLaboratories;
    private final Map<String, LaboratoryDefinition> laboratories;
    private final Map<String, LaboratoryResetHandler> resetHandlers;

    @Autowired
    public LaboratoryServiceImpl(
            ObjectMapper objectMapper,
            List<LaboratoryResetHandler> resetHandlers,
            @Value("${lab.unsafe-lab.enabled:false}") boolean unsafeLabEnabled,
            @Value("${lab.keycloak.enabled:false}") boolean keycloakEnabled)
            throws IOException {
        this(
                objectMapper,
                resetHandlers,
                new PathMatchingResourcePatternResolver(),
                Map.of("unsafe-lab", unsafeLabEnabled, "oidc", keycloakEnabled));
    }

    /** Loads and validates every lab, gated ones included. */
    LaboratoryServiceImpl(
            ObjectMapper objectMapper, List<LaboratoryResetHandler> resetHandlers, ResourcePatternResolver resolver)
            throws IOException {
        this(objectMapper, resetHandlers, resolver, Map.of());
    }

    private LaboratoryServiceImpl(
            ObjectMapper objectMapper,
            List<LaboratoryResetHandler> resetHandlers,
            ResourcePatternResolver resolver,
            Map<String, Boolean> labGates)
            throws IOException {
        JsonNode catalogContent = LaboratoryTranslations.read(objectMapper, resolver.getResource(CATALOG));
        LaboratoryCatalog fullCatalog = objectMapper.treeToValue(catalogContent, LaboratoryCatalog.class);
        LaboratoryCatalog fullTurkishCatalog = objectMapper.treeToValue(
                translate(
                        objectMapper, resolver, catalogContent, "catalog.tr.json", LaboratoryTranslations.CATALOG_TEXT),
                LaboratoryCatalog.class);
        Map<String, LaboratoryDefinition> loaded = new LinkedHashMap<>();
        Map<String, LaboratoryDefinition> translated = new LinkedHashMap<>();
        for (Resource resource : resolver.getResources(LABS)) {
            JsonNode content = LaboratoryTranslations.read(objectMapper, resource);
            LaboratoryDefinition lab = objectMapper.treeToValue(content, LaboratoryDefinition.class);
            String filename = resource.getFilename();
            validate(lab, filename);
            if (loaded.putIfAbsent(lab.id(), lab) != null) {
                throw new IllegalStateException("Duplicate laboratory id: " + lab.id());
            }
            String layer = "labs/i18n/" + filename.replace(".json", ".tr.json");
            translated.put(
                    lab.id(),
                    objectMapper.treeToValue(
                            translate(objectMapper, resolver, content, layer, LaboratoryTranslations.LAB_TEXT),
                            LaboratoryDefinition.class));
        }
        validateCatalogReferences(fullCatalog, loaded);
        Set<String> hidden = labGates.entrySet().stream()
                .filter(entry -> !entry.getValue())
                .map(Map.Entry::getKey)
                .collect(Collectors.toUnmodifiableSet());
        this.catalog = withoutLaboratories(fullCatalog, hidden);
        this.turkishCatalog = withoutLaboratories(fullTurkishCatalog, hidden);
        loaded.keySet().removeAll(hidden);
        translated.keySet().removeAll(hidden);
        this.laboratories = Map.copyOf(loaded);
        this.turkishLaboratories = Map.copyOf(translated);
        this.resetHandlers = resetHandlers.stream()
                .collect(Collectors.toUnmodifiableMap(LaboratoryResetHandler::laboratoryId, Function.identity()));
    }

    /** Drops hidden labs, and any module that only pointed at hidden labs, from the catalog. */
    static LaboratoryCatalog withoutLaboratories(LaboratoryCatalog catalog, Set<String> hidden) {
        if (hidden.isEmpty()) {
            return catalog;
        }
        List<LaboratoryCatalog.ModuleGroup> groups = catalog.groups().stream()
                .map(group -> new LaboratoryCatalog.ModuleGroup(
                        group.id(),
                        group.title(),
                        group.modules().stream()
                                .filter(module -> module.laboratoryIds() == null
                                        || module.laboratoryIds().isEmpty()
                                        || !hidden.containsAll(module.laboratoryIds()))
                                .map(module -> module.laboratoryIds() == null
                                        ? module
                                        : new LaboratoryCatalog.Module(
                                                module.id(),
                                                module.title(),
                                                module.icon(),
                                                module.phase(),
                                                module.status(),
                                                module.description(),
                                                module.laboratoryIds().stream()
                                                        .filter(id -> !hidden.contains(id))
                                                        .toList()))
                                .toList()))
                .toList();
        return new LaboratoryCatalog(catalog.version(), groups);
    }

    private static JsonNode translate(
            ObjectMapper mapper, ResourcePatternResolver resolver, JsonNode content, String filename, Pattern fields)
            throws IOException {
        Resource layer = resolver.getResource("classpath:laboratories/" + filename);
        return layer.exists()
                ? LaboratoryTranslations.overlay(content, LaboratoryTranslations.read(mapper, layer), fields, filename)
                : content;
    }

    private static boolean isTurkish() {
        return RequestLocaleResolver.TURKISH
                .getLanguage()
                .equals(LocaleContextHolder.getLocale().getLanguage());
    }

    private Map<String, LaboratoryDefinition> localizedLabs() {
        return isTurkish() ? turkishLaboratories : laboratories;
    }

    @Override
    public LaboratoryCatalog catalog() {
        return isTurkish() ? turkishCatalog : catalog;
    }

    @Override
    public List<LaboratoryDefinition> laboratories() {
        return localizedLabs().values().stream()
                .sorted(Comparator.comparing(LaboratoryDefinition::id))
                .toList();
    }

    @Override
    public LaboratoryDefinition laboratory(String id) {
        LaboratoryDefinition lab = localizedLabs().get(id);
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

    private static void validateCatalogReferences(
            LaboratoryCatalog catalog, Map<String, LaboratoryDefinition> laboratories) {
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
