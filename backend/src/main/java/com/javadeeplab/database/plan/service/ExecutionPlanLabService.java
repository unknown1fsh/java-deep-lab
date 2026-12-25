package com.javadeeplab.database.plan.service;

import com.javadeeplab.database.plan.dto.ExecutionPlanLabResult;
import com.javadeeplab.database.plan.model.ExecutionPlanExperiment;

/**
 * SQL-01 (#136): reads PostgreSQL's real execution plan of the same query before and after an index with
 * {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)}. Every experiment runs on one JDBC connection with
 * {@code autoCommit(false)}, creates its index with a unique name inside the transaction and always rolls the
 * transaction back in a finally block, so no index ever survives the request.
 */
public interface ExecutionPlanLabService {

    ExecutionPlanLabResult run(ExecutionPlanExperiment experiment);
}
