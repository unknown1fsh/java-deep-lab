package com.javadeeplab.database.lifecycle.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Cumulative bookkeeping of one entity lifecycle experiment. Each step is stored with its 1-based sequence number and
 * {@link #asMap(List)} turns the steps up to a given point into the {@code data.lifecycle} payload the Lifecycle view
 * reads: the entity name, the cumulative step list and the state of the last step.
 */
final class LifecycleTrace {

    static final String ENTITY = "LabNote";

    private final List<Step> steps = new ArrayList<>();

    void add(String operation, String state, boolean contains, Long id, String note) {
        steps.add(new Step(steps.size() + 1, operation, state, contains, id, note));
    }

    List<Step> steps() {
        return List.copyOf(steps);
    }

    String current() {
        return steps.isEmpty() ? null : steps.get(steps.size() - 1).state();
    }

    /** The cumulative {@code data.lifecycle} payload for the given prefix of steps. */
    static Map<String, Object> asMap(List<Step> cumulative) {
        Map<String, Object> lifecycle = new LinkedHashMap<>();
        lifecycle.put("entity", ENTITY);
        lifecycle.put("steps", cumulative.stream().map(LifecycleTrace::asMap).toList());
        lifecycle.put(
                "current",
                cumulative.isEmpty()
                        ? null
                        : cumulative.get(cumulative.size() - 1).state());
        return lifecycle;
    }

    private static Map<String, Object> asMap(Step step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("seq", step.seq());
        map.put("operation", step.operation());
        map.put("state", step.state());
        map.put("contains", step.contains());
        map.put("id", step.id() == null ? null : String.valueOf(step.id()));
        map.put("note", step.note());
        return map;
    }

    record Step(int seq, String operation, String state, boolean contains, Long id, String note) {}
}
