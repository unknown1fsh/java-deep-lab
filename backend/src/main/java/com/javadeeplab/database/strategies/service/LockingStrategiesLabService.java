package com.javadeeplab.database.strategies.service;

import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult;
import com.javadeeplab.database.strategies.model.LockingStrategiesExperiment;

/**
 * LK-03 (#132): runs the same lost-update race on PostgreSQL under eight locking strategies. Each strategy seeds one
 * {@code lab_lk_stock} row under its own UUID run id, opens two JDBC connections from the application DataSource and
 * steps transactions A and B in a fixed order on one thread, never waiting on a lock: conflicts surface immediately via
 * NOWAIT, {@code pg_try_advisory_xact_lock} or SQLSTATE 40001. A finally block rolls back and closes both connections
 * and deletes the run id rows. {@link LockingStrategiesExperiment#COMPARE} runs all eight strategies sequentially.
 */
public interface LockingStrategiesLabService {

    LockingStrategiesLabResult run(LockingStrategiesExperiment experiment);
}
