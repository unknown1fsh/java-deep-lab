package com.javadeeplab.springcore.mapping.dto;

import java.util.List;

/**
 * What one MapStruct mapping experiment observed on fresh transient objects: the mapping steps recorded in the trace
 * note and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the objects the generated mapper just mapped
 */
public record MapStructLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed on the mapped objects
     * @param type the value's type: {@code String} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
