package com.javadeeplab.database.optimistic.service;

import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult;
import com.javadeeplab.database.optimistic.model.OptimisticLockingExperiment;

/**
 * LK-01 (#126): runs the four optimistic locking experiments on PostgreSQL with detached entity copies and the
 * application's JPA {@code TransactionTemplate}. Each experiment seeds one {@code lab_lk_stock} row under its own run
 * id, reads the final state with a fresh query, deletes the row again and checks the observed facts against the
 * documented behaviour of a version column.
 */
public interface OptimisticLockingLabService {

    OptimisticLockingLabResult run(OptimisticLockingExperiment experiment);
}
