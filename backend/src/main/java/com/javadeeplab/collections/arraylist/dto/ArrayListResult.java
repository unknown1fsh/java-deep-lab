package com.javadeeplab.collections.arraylist.dto;

import java.util.List;

/**
 * What the capacity model produced for one experiment and what a real {@code java.util.ArrayList} answered for the
 * same operations.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param capacity the model's capacity after the last operation
 * @param size the number of elements held by the model
 * @param growths how many times the model allocated a new array (each grow and a shrinking trimToSize)
 * @param copiedElements the total number of elements copied into new arrays
 * @param calculations the real {@code ArrayList} values checked against the model
 */
public record ArrayListResult(
        String experiment, int capacity, int size, int growths, int copiedElements, List<Calculation> calculations) {

    /**
     * One expression and its result.
     *
     * @param type the simple name of the result's class, or {@code "capacity"} for a modelled growth
     * @param value the result as {@code String.valueOf} prints it
     * @param expected the value the model predicts, or {@code null} when the line only informs
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
