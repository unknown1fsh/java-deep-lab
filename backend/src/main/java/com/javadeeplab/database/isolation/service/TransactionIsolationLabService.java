package com.javadeeplab.database.isolation.service;

import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult;
import com.javadeeplab.database.isolation.model.TransactionIsolationExperiment;

/**
 * TX-02 (#122): runs the classic transaction isolation anomalies on PostgreSQL MVCC with two JDBC connections A and B
 * interleaved in a fixed order on one thread. Each experiment seeds rows in {@code lab_iso_account} under its own run
 * id, deletes them again in a finally block and checks the observed behaviour against PostgreSQL's documented
 * isolation semantics.
 */
public interface TransactionIsolationLabService {

    TransactionIsolationLabResult run(TransactionIsolationExperiment experiment);
}
