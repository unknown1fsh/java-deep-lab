package com.javadeeplab.laboratory.model;

import java.util.List;

import tools.jackson.databind.JsonNode;

/**
 * Laboratory content model (docs/LABORATORY_CATALOG.md, brief §49). Loaded from
 * {@code classpath:laboratories/labs/*.json}; adding a lab does not require UI code changes.
 */
public record LaboratoryDefinition(
        String id,
        String title,
        String category,
        String difficulty,
        String status,
        String description,
        List<String> prerequisites,
        List<String> learningObjectives,
        List<TheorySection> theoryContent,
        List<Scenario> scenarios,
        String expectedBehavior,
        List<String> expectedErrors,
        List<String> visualizations,
        List<String> sourceReferences,
        List<InterviewQuestion> interviewQuestions,
        List<Challenge> challenges,
        String estimatedDuration,
        List<String> completionCriteria,
        boolean resettable) {

    public record TheorySection(String title, String body) {
    }

    /** kind: HAPPY | BREAK | FIX | COMPARE; teachingStep: LEARN … REMEMBER (brief §3). */
    public record Scenario(
            String id,
            String title,
            String kind,
            String teachingStep,
            String description,
            List<ScenarioParameter> parameters,
            List<ScenarioStep> steps,
            List<String> expectedEventTypes,
            Mentor mentor) {
    }

    public record ScenarioParameter(String name, String label, String type, String defaultValue,
                                    List<String> options, String description) {
    }

    /**
     * One HTTP call. {@code path} and string values in {@code body} may contain {@code {{param.x}}},
     * {@code {{stepN.body.field}}} and {@code {{random}}} placeholders, resolved by the frontend runner.
     */
    public record ScenarioStep(String label, String actor, String method, String path, JsonNode body,
                               Integer expectStatus) {
    }

    public record Mentor(String whatHappened, String why, String underTheHood, String alternative,
                         String productionRisk, String interviewAngle) {
    }

    public record InterviewQuestion(String level, String type, String question, String answer,
                                    List<String> followUps) {
    }

    public record Challenge(String title, String description, String hint, String solution) {
    }
}
