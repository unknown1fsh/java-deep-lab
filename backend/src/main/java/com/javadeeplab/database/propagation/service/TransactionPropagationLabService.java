package com.javadeeplab.database.propagation.service;

import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult;
import com.javadeeplab.database.propagation.model.TransactionPropagationExperiment;

/**
 * TX-01 (#120): runs the seven Spring transaction propagation experiments through real {@code @Transactional} proxies
 * in a fresh child context on PostgreSQL. Each experiment writes rows to {@code lab_tx_event} under its own run id,
 * counts which rows survived, deletes them again and checks the observed transaction state against Spring's
 * documented semantics.
 */
public interface TransactionPropagationLabService {

    TransactionPropagationLabResult run(TransactionPropagationExperiment experiment);
}
