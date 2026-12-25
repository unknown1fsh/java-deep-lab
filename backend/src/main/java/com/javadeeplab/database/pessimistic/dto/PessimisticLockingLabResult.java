package com.javadeeplab.database.pessimistic.dto;

import java.util.List;

/**
 * What one pessimistic locking experiment observed on PostgreSQL with a raw JDBC lock holder A and a JPA contender B:
 * the facts checked against the generated SQL, the exception and the jobs B got, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed SQL, lock outcome, exception, SQLSTATE and cleanup
 */
public record PessimisticLockingLabResult(String experiment, List<Calculation> calculations) {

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
