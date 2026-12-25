package com.javadeeplab.database.deadlock.service;

import com.javadeeplab.database.deadlock.dto.DeadlockLabResult;
import com.javadeeplab.database.deadlock.model.DeadlockExperiment;

/**
 * DB-01 (#134): produces a real PostgreSQL deadlock and inspects lock waits with {@code pg_locks} and
 * {@code pg_blocking_pids}. Each experiment seeds two {@code lab_dl_account} rows for its own UUID run id, opens two
 * transactional JDBC connections A and B plus an auto-commit observer from the application DataSource, runs the
 * blocking UPDATE statements on worker threads and polls from the observer until a session is really waiting. A
 * finally block rolls back and closes all connections and deletes the run id rows.
 */
public interface DeadlockLabService {

    DeadlockLabResult run(DeadlockExperiment experiment);
}
