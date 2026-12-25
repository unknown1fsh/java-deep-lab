package com.javadeeplab.database.fkindex.dto;

import java.util.List;

/**
 * What one foreign key index experiment observed on PostgreSQL through the {@code pg_stat_xact_user_tables} counters
 * of {@code lab_fk_child}: the child scan deltas caused by deleting parents in a rolled-back transaction, the rows
 * reported by the catalog query and the state of the tables after the request, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed counters, catalog rows and table state
 */
public record FkIndexLabResult(String experiment, List<Calculation> calculations) {

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed during the experiment
     * @param type the value's type: {@code String}, {@code Integer}, {@code Boolean} or {@code Number}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact whether the observed value matches the expected one
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
