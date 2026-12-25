package com.javadeeplab.database.ddl.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import org.hibernate.boot.Metadata;
import org.hibernate.boot.MetadataSources;
import org.hibernate.boot.registry.StandardServiceRegistry;
import org.hibernate.boot.registry.StandardServiceRegistryBuilder;
import org.hibernate.dialect.PostgreSQLDialect;
import org.hibernate.tool.schema.TargetType;
import org.hibernate.tool.schema.internal.ExceptionHandlerHaltImpl;
import org.hibernate.tool.schema.spi.ContributableMatcher;
import org.hibernate.tool.schema.spi.ExceptionHandler;
import org.hibernate.tool.schema.spi.ExecutionOptions;
import org.hibernate.tool.schema.spi.SchemaManagementTool;
import org.hibernate.tool.schema.spi.ScriptTargetOutput;
import org.hibernate.tool.schema.spi.TargetDescriptor;
import org.springframework.stereotype.Component;

/**
 * Hibernate 7.4 production runner. Hibernate 7 removed the old {@code org.hibernate.tool.hbm2ddl.SchemaUpdate} class,
 * so update DDL is produced through the supported SPI: a separate {@code StandardServiceRegistry} built on the
 * application {@code DataSource} ({@code hibernate.connection.datasource}) with the PostgreSQL dialect and
 * {@code hibernate.hbm2ddl.auto=none} feeds a {@code MetadataSources} that loads only one {@code labs-ddl/*.orm.xml}
 * resource. The {@link SchemaManagementTool}'s {@code SchemaMigrator} is called with a {@link TargetDescriptor} whose
 * only target is {@link TargetType#SCRIPT} writing into memory, so Hibernate never executes DDL on the database. The
 * registry is destroyed in a finally block. The same registry pattern feeds the {@code SchemaValidator}. Only
 * {@link #flywayConflict(String)} touches DDL on a connection: one connection with {@code autoCommit=false},
 * {@code SET LOCAL statement_timeout = '5s'} and {@code SET LOCAL lock_timeout = '2s'}; the update statements and the
 * later Flyway-style ALTER run inside the transaction, a SAVEPOINT recovers the aborted transaction after SQLSTATE
 * 42701, {@code flyway_schema_history} is counted on the same default schema, and the transaction is always rolled back
 * in a finally block. PostgreSQL DDL is transactional, so nothing persists.
 */
@Component("ddlAutoHibernateSchemaToolRunner")
class HibernateSchemaToolRunner implements SchemaToolRunner {

    static final String DATASOURCE_SETTING = "hibernate.connection.datasource";
    static final String DIALECT_SETTING = "hibernate.dialect";
    static final String HBM2DDL_AUTO_SETTING = "hibernate.hbm2ddl.auto";
    static final String SHOW_SQL_SETTING = "hibernate.show_sql";
    static final String SHOW_SQL = "false";

    static final String SET_STATEMENT_TIMEOUT = "SET LOCAL statement_timeout = '5s'";
    static final String SET_LOCK_TIMEOUT = "SET LOCAL lock_timeout = '2s'";
    static final String SAVEPOINT = "SAVEPOINT lab_flyway_conflict";
    static final String ROLLBACK_TO_SAVEPOINT = "ROLLBACK TO SAVEPOINT lab_flyway_conflict";
    static final String FLYWAY_ALTER = "ALTER TABLE lab_ddl_customer ADD COLUMN nickname VARCHAR(60)";
    static final String HISTORY_COUNT_SQL =
            "SELECT count(*) FROM flyway_schema_history WHERE script ILIKE '%nickname%'";
    static final String NO_SQLSTATE = "none";

    private final DataSource dataSource;

    HibernateSchemaToolRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public UpdateScript updateScript(String mappingResource) {
        StandardServiceRegistry registry = registry();
        try {
            Metadata metadata = metadata(registry, mappingResource);
            ScriptCollector collector = new ScriptCollector();
            Map<String, Object> options = new LinkedHashMap<>();
            SchemaManagementTool tool = registry.requireService(SchemaManagementTool.class);
            tool.getSchemaMigrator(options)
                    .doMigration(metadata, executionOptions(options), ContributableMatcher.ALL, collector.descriptor());
            return collector.toUpdateScript();
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    @Override
    public ValidationOutcome validate(String mappingResource) {
        StandardServiceRegistry registry = registry();
        try {
            Metadata metadata = metadata(registry, mappingResource);
            Map<String, Object> options = new LinkedHashMap<>();
            SchemaManagementTool tool = registry.requireService(SchemaManagementTool.class);
            try {
                tool.getSchemaValidator(options)
                        .doValidation(metadata, executionOptions(options), ContributableMatcher.ALL);
                return ValidationOutcome.none();
            } catch (RuntimeException failure) {
                String message = failure.getMessage();
                return new ValidationOutcome(failure.getClass().getSimpleName(), message == null ? "" : message);
            }
        } finally {
            StandardServiceRegistryBuilder.destroy(registry);
        }
    }

    @Override
    public ConflictOutcome flywayConflict(String mappingResource) {
        UpdateScript script = updateScript(mappingResource);
        boolean applied = false;
        String sqlState = NO_SQLSTATE;
        int historyRows = -1;
        boolean rolledBack = false;
        try (Connection connection = dataSource.getConnection()) {
            boolean originalAutoCommit = connection.getAutoCommit();
            try {
                connection.setAutoCommit(false);
                prepareTransaction(connection);
                applied = applyStatements(connection, script.statements());
                sqlState = runFlywayStyleAlter(connection);
                historyRows = countHistoryRows(connection);
            } finally {
                rolledBack = rollbackQuietly(connection);
                restoreAutoCommit(connection, originalAutoCommit);
            }
        } catch (SQLException failure) {
            throw new IllegalStateException(
                    "ddl-auto flyway-conflict experiment failed with SQLSTATE " + sqlState(failure), failure);
        }
        return new ConflictOutcome(script, applied, sqlState, historyRows, rolledBack);
    }

    private StandardServiceRegistry registry() {
        return new StandardServiceRegistryBuilder()
                .applySetting(DATASOURCE_SETTING, dataSource)
                .applySetting(DIALECT_SETTING, PostgreSQLDialect.class.getName())
                .applySetting(HBM2DDL_AUTO_SETTING, "none")
                .applySetting(SHOW_SQL_SETTING, SHOW_SQL)
                .build();
    }

    private static Metadata metadata(StandardServiceRegistry registry, String mappingResource) {
        return new MetadataSources(registry).addResource(mappingResource).buildMetadata();
    }

    private static ExecutionOptions executionOptions(Map<String, Object> options) {
        return new ExecutionOptions() {
            @Override
            public Map<String, Object> getConfigurationValues() {
                return options;
            }

            @Override
            public boolean shouldManageNamespaces() {
                return false;
            }

            @Override
            public ExceptionHandler getExceptionHandler() {
                return ExceptionHandlerHaltImpl.INSTANCE;
            }
        };
    }

    /** Safety nets for the only transaction that executes DDL: no statement longer than 5 s, no lock wait over 2 s. */
    private static void prepareTransaction(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(SET_STATEMENT_TIMEOUT);
            statement.execute(SET_LOCK_TIMEOUT);
        }
    }

    /** Executes every update statement inside the open transaction; a failure propagates and the finally rolls back. */
    private static boolean applyStatements(Connection connection, List<String> statements) throws SQLException {
        for (String sql : statements) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        }
        return true;
    }

    /**
     * Runs the Flyway-style duplicate ALTER after the update DDL already added nickname, inside a savepoint. PostgreSQL
     * rejects it with SQLSTATE 42701 (duplicate_column); the savepoint recovers the transaction so the history query can
     * still run before the rollback.
     */
    private static String runFlywayStyleAlter(Connection connection) throws SQLException {
        try (Statement statement = connection.createStatement()) {
            statement.execute(SAVEPOINT);
        }
        try (Statement statement = connection.createStatement()) {
            statement.execute(FLYWAY_ALTER);
            return NO_SQLSTATE;
        } catch (SQLException failure) {
            try (Statement statement = connection.createStatement()) {
                statement.execute(ROLLBACK_TO_SAVEPOINT);
            }
            return sqlState(failure);
        }
    }

    /** Counts history rows whose script mentions nickname, on the same connection and default schema as Flyway. */
    private static int countHistoryRows(Connection connection) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(HISTORY_COUNT_SQL);
                ResultSet resultSet = statement.executeQuery()) {
            return resultSet.next() ? resultSet.getInt(1) : 0;
        }
    }

    private static boolean rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
            return true;
        } catch (SQLException ignored) {
            return false;
        }
    }

    private static void restoreAutoCommit(Connection connection, boolean originalAutoCommit) {
        try {
            connection.setAutoCommit(originalAutoCommit);
        } catch (SQLException ignored) {
            // Best effort; HikariCP resets connection state when the connection returns to the pool.
        }
    }

    /** Extracts the SQLSTATE of a SQL exception, walking the cause chain when wrapped. */
    static String sqlState(Throwable failure) {
        Throwable current = failure;
        while (current != null) {
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && !state.isBlank()) {
                    return state;
                }
            }
            current = current.getCause();
        }
        return NO_SQLSTATE;
    }

    /** Collects the commands Hibernate writes to the script target and strips the trailing delimiter per statement. */
    private static final class ScriptCollector {

        private final StringBuilder text = new StringBuilder();
        private final List<String> statements = new ArrayList<>();

        TargetDescriptor descriptor() {
            return new TargetDescriptor() {
                @Override
                public EnumSet<TargetType> getTargetTypes() {
                    return EnumSet.of(TargetType.SCRIPT);
                }

                @Override
                public ScriptTargetOutput getScriptTargetOutput() {
                    return new ScriptTargetOutput() {
                        @Override
                        public void prepare() {}

                        @Override
                        public void accept(String command) {
                            text.append(command).append('\n');
                            statements.add(stripDelimiter(command));
                        }

                        @Override
                        public void release() {}
                    };
                }
            };
        }

        UpdateScript toUpdateScript() {
            return new UpdateScript(text.toString(), statements);
        }

        private static String stripDelimiter(String command) {
            String sql = command == null ? "" : command.trim();
            while (sql.endsWith(";")) {
                sql = sql.substring(0, sql.length() - 1).trim();
            }
            return sql;
        }
    }
}
