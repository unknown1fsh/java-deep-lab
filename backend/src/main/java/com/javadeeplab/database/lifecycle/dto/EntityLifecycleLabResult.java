package com.javadeeplab.database.lifecycle.dto;

import java.util.List;

/**
 * What one entity lifecycle experiment observed with the real {@code EntityManager} on PostgreSQL: the lifecycle steps
 * recorded in the trace notes and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the entity states and values the EntityManager returned
 */
public record EntityLifecycleLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed during the experiment
     * @param type the value's type: {@code String}, {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
