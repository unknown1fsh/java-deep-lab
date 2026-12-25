package com.javadeeplab.database.plan.dto;

import java.util.List;

/**
 * What one execution plan experiment observed on PostgreSQL with {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} on
 * the seeded {@code lab_plan_order} table, before and after an index created inside a rolled-back transaction: the
 * facts checked against the real plan, in {@code calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calculations the facts checked against the observed plan, scan node, index usage and cleanup
 */
public record ExecutionPlanLabResult(String experiment, List<Calculation> calculations) {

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
