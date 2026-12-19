package com.javadeeplab.laboratory.service.impl;

import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.core.io.Resource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

final class LaboratoryTranslations {

    static final Pattern CATALOG_TEXT = Pattern.compile("/groups/\\d+/(title|modules/\\d+/(title|description))");
    static final Pattern LAB_TEXT = Pattern.compile("/(title|description|expectedBehavior|estimatedDuration"
            + "|(prerequisites|learningObjectives|completionCriteria)/\\d+"
            + "|theoryContent/\\d+/(title|body)"
            + "|scenarios/\\d+/(title|description|parameters/\\d+/(label|description)|steps/\\d+/label"
            + "|mentor/(whatHappened|why|underTheHood|alternative|productionRisk|interviewAngle))"
            + "|interviewQuestions/\\d+/(question|answer|followUps/\\d+)"
            + "|challenges/\\d+/(title|description|hint|solution))");

    private LaboratoryTranslations() {}

    static JsonNode read(ObjectMapper mapper, Resource resource) throws IOException {
        try (var input = resource.getInputStream()) {
            return mapper.readTree(input);
        }
    }

    static JsonNode overlay(JsonNode base, JsonNode translations, Pattern fields, String filename) {
        if (!translations.isObject()) {
            throw new IllegalStateException(filename + " must contain an object of JSON pointers");
        }
        JsonNode result = base.deepCopy();
        Map<String, JsonNode> expected = new LinkedHashMap<>();
        collect(result, "", fields, expected);
        for (var translation : translations.properties()) {
            String pointer = translation.getKey();
            if (!expected.containsKey(pointer)) {
                throw new IllegalStateException(
                        filename + " contains an unknown or non-translatable pointer: " + pointer);
            }
            if (!translation.getValue().isTextual()
                    || translation.getValue().asString().isBlank()) {
                throw new IllegalStateException(filename + " has no translation for " + pointer);
            }
        }
        for (String pointer : expected.keySet()) {
            JsonNode value = translations.get(pointer);
            if (value == null) {
                throw new IllegalStateException(filename + " has no translation for " + pointer);
            }
            int split = pointer.lastIndexOf('/');
            JsonNode parent = result.at(pointer.substring(0, split));
            String key = pointer.substring(split + 1);
            if (parent instanceof ObjectNode object) {
                object.set(key, value);
            } else {
                ((ArrayNode) parent).set(Integer.parseInt(key), value);
            }
        }
        return result;
    }

    private static void collect(JsonNode node, String path, Pattern fields, Map<String, JsonNode> expected) {
        if (node.isTextual() && fields.matcher(path).matches()) {
            expected.put(path, node);
        } else if (node.isObject()) {
            node.properties()
                    .forEach(entry -> collect(
                            entry.getValue(),
                            path + "/" + entry.getKey().replace("~", "~0").replace("/", "~1"),
                            fields,
                            expected));
        } else if (node.isArray()) {
            for (int i = 0; i < node.size(); i++) {
                collect(node.get(i), path + "/" + i, fields, expected);
            }
        }
    }
}
