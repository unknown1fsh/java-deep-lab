package com.javadeeplab.database.ddl.service.impl;

import java.util.List;

/**
 * Seam around Hibernate 7 schema tooling and the one JDBC transaction that applies DDL, so the service can be unit
 * tested without a database. The production implementation builds a separate Hibernate registry per mapping resource,
 * generates update DDL only as a script target (never a database target), runs the schema validator, and applies DDL
 * only inside a single transaction that is always rolled back.
 */
interface SchemaToolRunner {

    /** What Hibernate 7 generated for {@code hbm2ddl.auto=update}, as script text and individual statements. */
    record UpdateScript(String text, List<String> statements) {
        public UpdateScript {
            statements = List.copyOf(statements);
        }
    }

    /** What Hibernate 7's schema validator observed: the exception simple class name, or {@code none} with no message. */
    record ValidationOutcome(String exceptionClass, String message) {

        static final String NONE = "none";

        static ValidationOutcome none() {
            return new ValidationOutcome(NONE, "");
        }

        boolean failed() {
            return !NONE.equals(exceptionClass);
        }
    }

    /** What happened when the update script and a later Flyway ALTER ran in one rolled-back transaction. */
    record ConflictOutcome(
            UpdateScript updateScript,
            boolean updateDdlAppliedInTx,
            String flywaySqlState,
            int historyRowsMentioningNickname,
            boolean rolledBack) {}

    /** Generates the update DDL for one mapping resource as a script only; nothing is executed on the database. */
    UpdateScript updateScript(String mappingResource);

    /** Runs Hibernate's schema validator for one mapping resource against the real table. */
    ValidationOutcome validate(String mappingResource);

    /**
     * Applies the update script for one mapping resource on a single connection with {@code autoCommit=false}, then runs
     * a Flyway-style duplicate ALTER and counts {@code flyway_schema_history} rows matching nickname, and always rolls
     * the transaction back.
     */
    ConflictOutcome flywayConflict(String mappingResource);
}
