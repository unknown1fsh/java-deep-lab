package com.javadeeplab.database.specification.dto;

import java.util.List;

/**
 * What one Dynamic Query Builder experiment observed against PostgreSQL: the rendered filter tree, the real SQL
 * statement count recorded by the trace and the matching rows, checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the statements, rows and plan the experiment really produced
 */
public record SpecificationLabResult(String experiment, List<Calculation> calculations) {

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
