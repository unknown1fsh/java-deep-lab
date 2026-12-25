package com.javadeeplab.database.isolation.dto;

import java.util.List;

/**
 * What one transaction isolation experiment observed with two JDBC connections against PostgreSQL: the isolation
 * levels, reads, anomaly flag and SQLSTATE checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed PostgreSQL behaviour
 */
public record TransactionIsolationLabResult(String experiment, List<Calculation> calculations) {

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
