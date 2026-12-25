package com.javadeeplab.database.rollback.service;

import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult;
import com.javadeeplab.database.rollback.model.TransactionRollbackExperiment;

/**
 * TX-03 (#124): runs the eight Spring transaction rollback-rule experiments through real {@code @Transactional}
 * proxies in a fresh child context on PostgreSQL. Each experiment writes rows to {@code lab_tx_event} under its own
 * run id, counts which rows survived, deletes them again and checks the observed rollback outcome against Spring's
 * documented semantics.
 */
public interface TransactionRollbackLabService {

    TransactionRollbackLabResult run(TransactionRollbackExperiment experiment);
}
