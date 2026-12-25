package com.javadeeplab.database.deadlock.service.impl;

import java.util.List;

/**
 * Captures the SQL statements the Learning Trace Engine recorded while transactions A and B ran one deadlock lab
 * step, so the SQL shown in the trace comes from the datasource-proxy observations, never from a hard-coded string.
 */
interface DeadlockSqlCapture {

    Meter start();

    /** One measurement: the SQL statements recorded between {@link #start()} and now. */
    interface Meter {

        /** SQL statements in execution order, as they reached the PostgreSQL driver. */
        List<String> statements();
    }
}
