package com.javadeeplab.database.rollback.dto;

import java.util.List;

/**
 * What one transaction rollback experiment observed through real Spring {@code @Transactional} proxies against
 * PostgreSQL: whether the transaction rolled back, the exception that reached the caller, the surviving rows and the
 * checked facts in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the real rollback outcome and the surviving rows
 */
public record TransactionRollbackLabResult(String experiment, List<Calculation> calculations) {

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
