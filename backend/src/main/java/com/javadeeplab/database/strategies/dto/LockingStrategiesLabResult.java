package com.javadeeplab.database.strategies.dto;

import java.util.List;

/**
 * What one locking strategy experiment observed on PostgreSQL with two JDBC connections A and B on one thread: the
 * facts checked against the real final row and the captured SQL, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed final stock, B outcome, SQLSTATE, retries and cleanup
 */
public record LockingStrategiesLabResult(String experiment, List<Calculation> calculations) {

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
