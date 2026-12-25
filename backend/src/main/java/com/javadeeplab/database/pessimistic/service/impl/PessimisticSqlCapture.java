package com.javadeeplab.database.pessimistic.service.impl;

import java.util.List;

/**
 * Captures the SQL statements the Learning Trace Engine recorded while contender B ran one pessimistic locking
 * experiment, so the lock clauses Hibernate generated ({@code nowait}, {@code skip locked} or a plain
 * {@code for update}) come from the datasource-proxy observations, never from a hard-coded string.
 */
interface PessimisticSqlCapture {

    Meter start();

    /** One measurement: the SQL statements recorded between {@link #start()} and now. */
    interface Meter {

        /** SQL statements in execution order, as they reached the PostgreSQL driver. */
        List<String> statements();
    }
}
