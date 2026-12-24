package com.javadeeplab.database.nplusone.dto;

import java.util.List;

/**
 * What one N+1 query experiment observed against PostgreSQL: the real SQL statement count recorded by the trace and
 * the loaded orders and lines, checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the statements and rows the experiment really produced
 */
public record NPlusOneLabResult(String experiment, List<Calculation> calculations) {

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
