package com.javadeeplab.javacore.money.dto;

import java.util.List;

/**
 * What the JVM computed for one experiment.
 *
 * @param mismatches how many calculations differ from the value a person counting money expects
 */
public record MoneyResult(String experiment, List<Calculation> calculations, int mismatches) {

    /**
     * One expression and its result.
     *
     * @param type the simple name of the result's class, or of the exception it threw
     * @param value the result as {@code String.valueOf} prints it, or the exception's message
     * @param expected the value a person counting money expects, or {@code null} when the line only informs
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
