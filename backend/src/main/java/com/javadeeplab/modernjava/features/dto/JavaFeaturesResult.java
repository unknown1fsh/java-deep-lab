package com.javadeeplab.modernjava.features.dto;

import java.util.List;

/**
 * What one Java features experiment observed in the running JVM: the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts observed in this JVM, checked against what the lab teaches
 */
public record JavaFeaturesResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the Java expression or API probe that ran
     * @param type the value's type: {@code Integer}, {@code Boolean}, {@code String}, {@code List}, {@code Set},
     *     {@code Map} or {@code Map.Entry}
     * @param value the observed value as {@code String.valueOf} prints it
     * @param expected the value the lab teaches, or {@code null} when the line only informs
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
