package com.javadeeplab.database.pessimistic.service;

import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult;
import com.javadeeplab.database.pessimistic.model.PessimisticLockingExperiment;

/**
 * LK-02 (#128): runs the five pessimistic locking experiments on PostgreSQL. Each experiment seeds five
 * {@code lab_lk_job} rows under its own run id, holds a row lock on a raw JDBC connection A with
 * {@code SELECT ... FOR UPDATE} or {@code FOR SHARE} and lets B contend through JPA inside a
 * {@code TransactionTemplate} with {@code PESSIMISTIC_WRITE} or {@code PESSIMISTIC_READ} and the
 * {@code jakarta.persistence.lock.timeout} hint. A finally block rolls back and closes A and deletes the run id rows.
 */
public interface PessimisticLockingLabService {

    PessimisticLockingLabResult run(PessimisticLockingExperiment experiment);
}
