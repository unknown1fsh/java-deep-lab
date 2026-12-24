package com.javadeeplab.jvm.memory.dto;

import java.util.List;

/**
 * What one JVM memory experiment observed in an isolated child JVM: the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts observed in the child process, checked against what the lab teaches
 */
public record JvmMemoryResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression inside the child JVM and its observed value.
     *
     * @param expression the fact observed from the child JVM's output
     * @param type the value's type: {@code Integer}, {@code Boolean}, {@code Double} or {@code String}
     * @param value the observed value as text
     * @param expected the value the lab teaches, or {@code null} when the row only informs
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
