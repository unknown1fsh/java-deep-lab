package com.javadeeplab.database.optimistic.service.impl;

import java.util.List;

/**
 * Captures the SQL statements the Learning Trace Engine recorded during one part of an optimistic locking
 * experiment. The version-sql experiment starts a meter before B's failed write so the UPDATE text and its affected
 * row count come from the datasource-proxy observations, never from a hard-coded string.
 */
interface OptimisticSqlCapture {

    Meter start();

    /** One measurement: the SQL statements recorded between {@link #start()} and now. */
    interface Meter {

        /** SQL statements in execution order, each with the affected row count when datasource-proxy reported one. */
        List<SqlStatement> statements();
    }

    /** One recorded SQL statement with its affected rows (only updates report a count). */
    record SqlStatement(String sql, Integer affectedRows) {}
}
