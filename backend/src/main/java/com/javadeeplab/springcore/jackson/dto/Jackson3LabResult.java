package com.javadeeplab.springcore.jackson.dto;

import java.util.List;

/**
 * What one Jackson 3 defaults experiment observed from the plain mapper, the Spring Boot bean and the builder that
 * restores the Jackson 2 default: the checked facts in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against what each mapper really enabled and did
 */
public record Jackson3LabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed from the mapper
     * @param type the value's type: {@code String}, {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
