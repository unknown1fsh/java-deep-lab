package com.javadeeplab.springcore.validation.dto;

import java.util.List;

/**
 * What one validation experiment observed from the real {@code jakarta.validation.Validator} bean: the violations
 * recorded in the trace note and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the violations the validator returned
 */
public record CustomValidationLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed from the validation result
     * @param type the value's type: {@code String}, {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
