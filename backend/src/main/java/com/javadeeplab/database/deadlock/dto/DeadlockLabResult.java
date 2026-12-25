package com.javadeeplab.database.deadlock.dto;

import java.util.List;

/**
 * What one deadlock experiment observed on PostgreSQL with two transactional JDBC connections A and B plus an
 * auto-commit observer: the facts checked against the real final balances and the captured SQL, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed deadlock victim, lock waits and cleanup
 */
public record DeadlockLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed during the experiment
     * @param type the value's type: {@code String}, {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact whether the observed value matches the expected one
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
