package com.javadeeplab.database.propagation.dto;

import java.util.List;

/**
 * What one transaction propagation experiment observed through real Spring {@code @Transactional} proxies against
 * PostgreSQL: the facts about the inner call and its rollback outcome checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the real transaction state and the surviving rows
 */
public record TransactionPropagationLabResult(String experiment, List<Calculation> calculations) {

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
