package com.javadeeplab.concurrency.virtual.dto;

import java.util.List;

/**
 * What one virtual threads experiment observed while real threads ran in this JVM: the facts checked in
 * {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts observed from the real run, checked against what the lab teaches where fixed
 */
public record VirtualThreadsResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed from the threads that ran
     * @param type the value's type: {@code Integer}, {@code Boolean}, {@code Double} or {@code String}
     * @param value the observed value as text
     * @param expected the value the lab teaches, or {@code null} when the row only informs
     * @param exact {@code value.equals(expected)}, or {@code null} when there is no expected value
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
