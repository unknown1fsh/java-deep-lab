package com.javadeeplab.database.plan.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the execution plan lab, by URL slug. */
public enum ExecutionPlanExperiment {
    /** No index: PostgreSQL scans all 20 000 rows with a Seq Scan to find one order_no. */
    NO_INDEX("no-index"),
    /** An index on order_no lets the planner switch the same query to an Index Scan for 1 row. */
    WITH_INDEX("with-index"),
    /** An index on status is not used for status = 'NEW' because it matches half the table: Seq Scan stays. */
    LOW_SELECTIVITY("low-selectivity"),
    /** An index on email is not used by lower(email) = ? because the function wraps the indexed column. */
    FUNCTION_ON_COLUMN("function-on-column"),
    /** An expression index on lower(email) lets the same lower(email) = ? query use the created index. */
    EXPRESSION_INDEX("expression-index");

    private final String slug;

    ExecutionPlanExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static ExecutionPlanExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Execution plan experiment", slug));
    }
}
