package com.javadeeplab.database.optimistic.dto;

import java.util.List;

/**
 * What one optimistic locking experiment observed on PostgreSQL inside {@code TransactionTemplate} transactions: the
 * facts checked against the final row and the data the lab teaches, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed reads, writes, exception and final row
 */
public record OptimisticLockingLabResult(String experiment, List<Calculation> calculations) {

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
