package com.javadeeplab.database.specification.service.impl;

import java.util.List;

/**
 * Measures the real SQL statements executed while one Dynamic Query Builder experiment runs. The production
 * implementation diffs the SQL events the Learning Trace Engine recorded for the current request, so the count comes
 * from datasource-proxy and the JDBC driver, never from a hard-coded number.
 */
interface SqlCounter {

    /** Starts measuring before the experiment runs its query. */
    Meter start();

    /** One measurement: the SQL statements recorded between {@link #start()} and now. */
    interface Meter {

        /** The number of SQL statements executed since the meter started. */
        int statements();

        /** Up to the first three SQL strings, each truncated to 300 characters. */
        List<String> sample();
    }
}
