package com.javadeeplab.collections.hashmap.dto;

import java.util.List;

/**
 * What the bucket model produced for one experiment and what a real {@code java.util.HashMap} answered for the same
 * keys.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param finalCapacity the model's capacity after the last put
 * @param size the number of keys held by the model
 * @param resizes how many times the model doubled its table
 * @param calculations the real {@code HashMap} values checked against the model
 */
public record HashMapResult(
        String experiment, int finalCapacity, int size, int resizes, List<Calculation> calculations) {

    /**
     * One expression and its result.
     *
     * @param type the simple name of the result's class
     * @param value the result as {@code String.valueOf} prints it
     * @param expected the value the model and the keys predict
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
