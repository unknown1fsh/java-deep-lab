package com.javadeeplab.database.fkindex.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.javadeeplab.database.fkindex.dto.FkIndexLabResult;
import com.javadeeplab.database.fkindex.dto.FkIndexLabResult.Calculation;
import com.javadeeplab.database.fkindex.model.FkIndexExperiment;
import com.javadeeplab.database.fkindex.service.FkIndexLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Shows that PostgreSQL does not index the child side of a foreign key on the seeded {@code lab_fk_parent} (1 000
 * rows) and {@code lab_fk_child} (50 000 rows, only parents 1..500 have children, no index on {@code parent_id})
 * tables. Every experiment gets a UUID request id and reads the child table's {@code seq_scan} and {@code idx_scan}
 * counters from {@code pg_stat_xact_user_tables} before and after deleting parents on one JDBC connection with
 * {@code autoCommit(false)}, {@code SET LOCAL statement_timeout = '5s'} and {@code SET LOCAL lock_timeout = '2s'};
 * the finally block always rolls the transaction back and restores autoCommit. {@code no-index} deletes childless
 * parent 501 without an index: the RI check trigger scans all 50 000 child rows once (seq_scan delta 1, idx_scan delta
 * 0, 1 row deleted). {@code with-index} creates {@code lab_fk_idx_<8 hex chars>} on {@code lab_fk_child(parent_id)}
 * inside the transaction and runs the same delete (seq_scan delta 0, idx_scan delta 1, 1 row deleted).
 * {@code batch-delete} deletes childless parents 501..520 in two separate rolled-back transactions: without an index
 * the per-row RI check scans the child table 20 times (seq_scan delta 20, idx_scan delta 0), and with the index it
 * uses 20 index scans (seq_scan delta 0, idx_scan delta 20). {@code find-missing} runs a read-only catalog query over
 * {@code pg_constraint} and {@code pg_index} listing foreign keys on {@code lab_fk_%} tables whose leading FK
 * column(s) are not the leading column(s) of any valid index, which returns exactly one row: {@code lab_fk_child},
 * {@code lab_fk_child_parent_fk}, {@code parent_id}. After the rollback the service checks through {@link JdbcTemplate}
 * that {@code lab_fk_parent} still has 1 000 rows, {@code lab_fk_child} still has 50 000 rows and no
 * {@code lab_fk_idx_%} index exists in {@code pg_indexes}. Every step is an OBSERVED note whose data holds the
 * counters before and after, their deltas, the deleted row count and the SQL captured from the trace SQL events
 * through {@code fkIndexSqlCapture}, followed by a rollback note and a final checked note with {@code
 * data.calculations}.
 */
@Service
public class FkIndexLabServiceImpl implements FkIndexLabService {

    static final String SET_STATEMENT_TIMEOUT = "SET LOCAL statement_timeout = '5s'";
    static final String SET_LOCK_TIMEOUT = "SET LOCAL lock_timeout = '2s'";
    static final String CREATE_INDEX_TEMPLATE = "CREATE INDEX %s ON lab_fk_child (parent_id)";
    static final String INDEX_PREFIX = "lab_fk_idx_";
    static final String DELETE_ONE = "DELETE FROM lab_fk_parent WHERE id = ?";
    static final String DELETE_RANGE = "DELETE FROM lab_fk_parent WHERE id BETWEEN ? AND ?";
    static final String READ_CHILD_COUNTERS =
            "SELECT seq_scan, COALESCE(idx_scan,0) FROM pg_stat_xact_user_tables WHERE relname = 'lab_fk_child'";
    static final String MISSING_FK_INDEX_QUERY = """
            SELECT c.relname AS table_name,
                   con.conname AS constraint_name,
                   string_agg(a.attname, ',' ORDER BY k.ord) AS column_names
            FROM pg_constraint con
            JOIN pg_class c ON c.oid = con.conrelid
            JOIN LATERAL unnest(con.conkey) WITH ORDINALITY AS k(attnum, ord) ON true
            JOIN pg_attribute a ON a.attrelid = con.conrelid AND a.attnum = k.attnum
            WHERE con.contype = 'f'
              AND c.relname LIKE 'lab_fk_%'
              AND NOT EXISTS (
                  SELECT 1
                  FROM pg_index i
                  WHERE i.indrelid = con.conrelid
                    AND i.indisvalid
                    AND i.indnkeyatts >= cardinality(con.conkey)
                    AND NOT EXISTS (
                        SELECT 1
                        FROM unnest(con.conkey) WITH ORDINALITY AS fk(attnum, ord)
                        WHERE i.indkey[(fk.ord - 1)::int] IS DISTINCT FROM fk.attnum
                    )
              )
            GROUP BY c.relname, con.conname
            ORDER BY c.relname, con.conname
            """;

    static final String COUNT_PARENTS = "SELECT count(*) FROM lab_fk_parent";
    static final String COUNT_CHILDREN = "SELECT count(*) FROM lab_fk_child";
    static final String COUNT_LAB_INDEXES =
            "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_fk_child' AND indexname LIKE 'lab_fk_idx_%'";

    static final long SINGLE_PARENT_ID = 501;
    static final long BATCH_FIRST_PARENT_ID = 501;
    static final long BATCH_LAST_PARENT_ID = 520;
    static final long PARENT_ROWS = 1000;
    static final long CHILD_ROWS = 50000;

    static final int NO_INDEX_SEQ_SCAN_DELTA = 1;
    static final int NO_INDEX_IDX_SCAN_DELTA = 0;
    static final int NO_INDEX_DELETED_ROWS = 1;
    static final int WITH_INDEX_SEQ_SCAN_DELTA = 0;
    static final int WITH_INDEX_IDX_SCAN_DELTA = 1;
    static final int WITH_INDEX_DELETED_ROWS = 1;
    static final int BATCH_ROWS = 20;
    static final int BATCH_NO_INDEX_SEQ_SCAN_DELTA = 20;
    static final int BATCH_NO_INDEX_IDX_SCAN_DELTA = 0;
    static final int BATCH_WITH_INDEX_SEQ_SCAN_DELTA = 0;
    static final int BATCH_WITH_INDEX_IDX_SCAN_DELTA = 20;
    static final int MISSING_FK_ROWS = 1;
    static final String EXPECTED_TABLE = "lab_fk_child";
    static final String EXPECTED_CONSTRAINT = "lab_fk_child_parent_fk";
    static final String EXPECTED_COLUMN = "parent_id";

    static final String CHILD_TABLE = "lab_fk_child";
    static final String NO_SQLSTATE = "none";

    private static final String CLASS_NAME = FkIndexLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public FkIndexLabServiceImpl(
            DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder, FkIndexSqlCapture sqlCapture) {
        this(jdbcTemplate, recorder, new JdbcExperimentRunner(dataSource, sqlCapture));
    }

    FkIndexLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public FkIndexLabResult run(FkIndexExperiment experiment) {
        UUID requestId = UUID.randomUUID();
        String indexName = indexName(requestId);
        Observation observation = runner.run(experiment, requestId, indexName);
        StateCheck state = checkState();

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("fk04.step.explanation");
        for (Step step : observation.steps()) {
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, step.title())
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(stepExplanation)
                    .status(TraceStatus.SUCCESS)
                    .data(step.data()));
        }
        recorder.record(TraceRecorder.event(
                        EventType.NOTE, Layer.SERVICE, TraceText.get("fk04.step.rollback", state.labIndexes()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(stepExplanation)
                .status(TraceStatus.SUCCESS)
                .data(Map.of(
                        "fkStep",
                        "rollback",
                        "indexName",
                        indexName,
                        "labIndexesLeft",
                        Math.toIntExact(state.labIndexes()))));

        List<Calculation> calculations = calculations(experiment, observation, state);
        recordChecked(slug, methodName, "fk04.explain." + slug, calculations);
        return new FkIndexLabResult(slug, calculations);
    }

    private StateCheck checkState() {
        long parentRows = count(COUNT_PARENTS);
        long childRows = count(COUNT_CHILDREN);
        long labIndexes = count(COUNT_LAB_INDEXES);
        return new StateCheck(parentRows, childRows, labIndexes);
    }

    private long count(String sql) {
        Long count = jdbcTemplate.queryForObject(sql, Long.class);
        return count == null ? 0 : count;
    }

    private void recordChecked(String slug, String methodName, String explanationKey, List<Calculation> calculations) {
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("fk04.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get(explanationKey))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(FkIndexLabServiceImpl::asMap).toList())));
    }

    /** The unique index name of one request: {@code lab_fk_idx_} plus 8 lowercase hex chars of the request UUID. */
    static String indexName(UUID requestId) {
        return INDEX_PREFIX + requestId.toString().replace("-", "").substring(0, 8);
    }

    static String methodName(FkIndexExperiment experiment) {
        return switch (experiment) {
            case NO_INDEX -> "noIndex";
            case WITH_INDEX -> "withIndex";
            case BATCH_DELETE -> "batchDelete";
            case FIND_MISSING -> "findMissing";
        };
    }

    /**
     * Builds the checked facts for one experiment from what the runner observed and the table state read after the
     * rollback. Expected values are PostgreSQL's behavior for this schema, hard-coded per experiment; every row is
     * exact only when the observed value matches the expected one. Every experiment ends with the same four state
     * rows: the row counts of both tables, whether both are unchanged and the number of lab indexes left after
     * rollback.
     */
    static List<Calculation> calculations(FkIndexExperiment experiment, Observation observed, StateCheck state) {
        List<Calculation> calculations = new ArrayList<>();
        switch (experiment) {
            case NO_INDEX -> {
                DeleteResult deleted = observed.noIndexDelete();
                calculations.add(number("child seq_scan delta", deleted.seqScanDelta(), NO_INDEX_SEQ_SCAN_DELTA));
                calculations.add(number("child idx_scan delta", deleted.idxScanDelta(), NO_INDEX_IDX_SCAN_DELTA));
                calculations.add(number("deleted rows", deleted.deletedRows(), NO_INDEX_DELETED_ROWS));
            }
            case WITH_INDEX -> {
                DeleteResult deleted = observed.withIndexDelete();
                calculations.add(number("child seq_scan delta", deleted.seqScanDelta(), WITH_INDEX_SEQ_SCAN_DELTA));
                calculations.add(number("child idx_scan delta", deleted.idxScanDelta(), WITH_INDEX_IDX_SCAN_DELTA));
                calculations.add(number("deleted rows", deleted.deletedRows(), WITH_INDEX_DELETED_ROWS));
            }
            case BATCH_DELETE -> {
                DeleteResult without = observed.noIndexDelete();
                DeleteResult with = observed.withIndexDelete();
                calculations.add(
                        number("without index seq_scan delta", without.seqScanDelta(), BATCH_NO_INDEX_SEQ_SCAN_DELTA));
                calculations.add(
                        number("without index idx_scan delta", without.idxScanDelta(), BATCH_NO_INDEX_IDX_SCAN_DELTA));
                calculations.add(number("without index deleted rows", without.deletedRows(), BATCH_ROWS));
                calculations.add(
                        number("with index seq_scan delta", with.seqScanDelta(), BATCH_WITH_INDEX_SEQ_SCAN_DELTA));
                calculations.add(
                        number("with index idx_scan delta", with.idxScanDelta(), BATCH_WITH_INDEX_IDX_SCAN_DELTA));
                calculations.add(number("with index deleted rows", with.deletedRows(), BATCH_ROWS));
            }
            case FIND_MISSING -> {
                List<MissingForeignKey> missing = observed.missingForeignKeys();
                MissingForeignKey first = missing.isEmpty() ? new MissingForeignKey("", "", "") : missing.getFirst();
                calculations.add(number("missing FK index rows", missing.size(), MISSING_FK_ROWS));
                calculations.add(text("table", first.table(), EXPECTED_TABLE));
                calculations.add(text("constraint", first.constraint(), EXPECTED_CONSTRAINT));
                calculations.add(text("leading FK column", first.columns(), EXPECTED_COLUMN));
            }
        }
        calculations.add(number("lab_fk_parent rows after request", state.parentRows(), PARENT_ROWS));
        calculations.add(number("lab_fk_child rows after request", state.childRows(), CHILD_ROWS));
        calculations.add(bool(
                "rows unchanged after request",
                state.parentRows() == PARENT_ROWS && state.childRows() == CHILD_ROWS,
                true));
        calculations.add(number("lab indexes left after rollback", state.labIndexes(), 0));
        return List.copyOf(calculations);
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean isLabStatement(String sql) {
        return normalizeSql(sql).contains("lab_fk_");
    }

    /**
     * Extracts the SQLSTATE of a SQL exception, walking the cause chain when the exception is wrapped, and returns
     * {@code none} when no cause carries a SQLSTATE.
     */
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

    private static Calculation number(String expression, Number value, long expected) {
        String actual = value == null ? "null" : String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Boolean", actual, wanted, actual.equals(wanted));
    }

    private static Calculation text(String expression, String value, String expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    /** Runs one experiment against PostgreSQL and returns what it observed before the table state check. */
    interface ExperimentRunner {

        Observation run(FkIndexExperiment experiment, UUID requestId, String indexName);
    }

    /** One observed step: its localized title and note data. */
    record Step(String title, Map<String, Object> data) {}

    /**
     * What one experiment observed: the recorded steps, the child counter deltas of the delete without an index (used
     * by {@code no-index} and the first part of {@code batch-delete}), the deltas of the delete with the created index
     * (used by {@code with-index} and the second part of {@code batch-delete}; null otherwise) and the rows returned
     * by the catalog query of {@code find-missing} (empty otherwise).
     */
    record Observation(
            List<Step> steps,
            DeleteResult noIndexDelete,
            DeleteResult withIndexDelete,
            List<MissingForeignKey> missingForeignKeys) {}

    /**
     * The child table counters around one DELETE: the {@code seq_scan} and {@code idx_scan} values before and after
     * the statement, the affected parent rows and the captured SQL of the step.
     */
    record DeleteResult(
            int seqScanBefore, int seqScanAfter, int idxScanBefore, int idxScanAfter, int deletedRows, String sql) {

        int seqScanDelta() {
            return seqScanAfter - seqScanBefore;
        }

        int idxScanDelta() {
            return idxScanAfter - idxScanBefore;
        }
    }

    /** One row returned by the catalog query: the table, the foreign key constraint and its ordered FK columns. */
    record MissingForeignKey(String table, String constraint, String columns) {}

    /** The verified state of both tables and the lab index count after the rollback. */
    record StateCheck(long parentRows, long childRows, long labIndexes) {}

    /** Counters read from {@code pg_stat_xact_user_tables} for {@code lab_fk_child}. */
    private record ScanCounters(long seqScan, long idxScan) {}

    /** The result of the second batch transaction: the index creation step and the measured delete. */
    private record BatchWithIndex(Step createStep, DeleteResult delete) {}

    /** One unit of JDBC work inside a transaction that is always rolled back. */
    @FunctionalInterface
    private interface SqlWork<T> {

        T run(Connection connection) throws SQLException;
    }

    /** Opens one autoCommit false connection from the application DataSource and runs one experiment. */
    private static final class JdbcExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;
        private final FkIndexSqlCapture sqlCapture;

        private JdbcExperimentRunner(DataSource dataSource, FkIndexSqlCapture sqlCapture) {
            this.dataSource = dataSource;
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(FkIndexExperiment experiment, UUID requestId, String indexName) {
            try {
                return switch (experiment) {
                    case NO_INDEX -> noIndex();
                    case WITH_INDEX -> withIndex(indexName);
                    case BATCH_DELETE -> batchDelete(indexName);
                    case FIND_MISSING -> findMissing(indexName);
                };
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Foreign key index experiment " + experiment.slug() + " failed with SQLSTATE "
                                + sqlState(failure),
                        failure);
            }
        }

        /**
         * Runs {@code work} on one connection from the application DataSource with autoCommit false and the statement
         * and lock timeouts set locally; the finally block always rolls the transaction back and restores autoCommit.
         */
        private <T> T inTransaction(SqlWork<T> work) throws SQLException {
            try (Connection connection = dataSource.getConnection()) {
                boolean originalAutoCommit = connection.getAutoCommit();
                try {
                    connection.setAutoCommit(false);
                    prepareTransaction(connection);
                    return work.run(connection);
                } finally {
                    rollbackQuietly(connection);
                    try {
                        connection.setAutoCommit(originalAutoCommit);
                    } catch (SQLException ignored) {
                        // Best effort; HikariCP resets connection state when the connection returns to the pool.
                    }
                }
            }
        }

        /** Safety nets only: no statement of this lab may run longer than 5 s or wait for a lock longer than 2 s. */
        private static void prepareTransaction(Connection connection) throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute(SET_STATEMENT_TIMEOUT);
                statement.execute(SET_LOCK_TIMEOUT);
            }
        }

        private Observation noIndex() throws SQLException {
            return inTransaction(connection -> {
                DeleteResult result = deleteOne(connection);
                Step step = new Step(
                        TraceText.get(
                                "fk04.step.noIndex",
                                SINGLE_PARENT_ID,
                                result.seqScanDelta(),
                                result.idxScanDelta(),
                                result.deletedRows()),
                        deleteData("delete-without-index", result, null));
                return new Observation(List.of(step), result, null, List.of());
            });
        }

        private Observation withIndex(String indexName) throws SQLException {
            return inTransaction(connection -> {
                Step createStep = createIndex(connection, indexName);
                DeleteResult result = deleteOne(connection);
                Step deleteStep = new Step(
                        TraceText.get(
                                "fk04.step.withIndex",
                                SINGLE_PARENT_ID,
                                indexName,
                                result.seqScanDelta(),
                                result.idxScanDelta(),
                                result.deletedRows()),
                        deleteData("delete-with-index", result, indexName));
                return new Observation(List.of(createStep, deleteStep), null, result, List.of());
            });
        }

        /**
         * Two separate rolled-back transactions: the first deletes childless parents 501..520 without an index, the
         * second creates the index on parent_id on a fresh connection and repeats the same batch delete.
         */
        private Observation batchDelete(String indexName) throws SQLException {
            DeleteResult without = inTransaction(this::deleteBatch);
            Step withoutStep = new Step(
                    TraceText.get(
                            "fk04.step.batchWithoutIndex",
                            BATCH_FIRST_PARENT_ID,
                            BATCH_LAST_PARENT_ID,
                            without.seqScanDelta(),
                            without.idxScanDelta(),
                            without.deletedRows()),
                    deleteData("delete-without-index-batch", without, null));
            BatchWithIndex second = inTransaction(connection -> {
                Step createStep = createIndex(connection, indexName);
                DeleteResult with = deleteBatch(connection);
                return new BatchWithIndex(createStep, with);
            });
            DeleteResult with = second.delete();
            Step withStep = new Step(
                    TraceText.get(
                            "fk04.step.batchWithIndex",
                            BATCH_FIRST_PARENT_ID,
                            BATCH_LAST_PARENT_ID,
                            indexName,
                            with.seqScanDelta(),
                            with.idxScanDelta(),
                            with.deletedRows()),
                    deleteData("delete-with-index-batch", with, indexName));
            return new Observation(List.of(withoutStep, second.createStep(), withStep), without, with, List.of());
        }

        private Observation findMissing(String indexName) throws SQLException {
            return inTransaction(connection -> {
                FkIndexSqlCapture.Meter meter = sqlCapture.start();
                List<MissingForeignKey> missing = new ArrayList<>();
                try (PreparedStatement statement = connection.prepareStatement(MISSING_FK_INDEX_QUERY);
                        ResultSet resultSet = statement.executeQuery()) {
                    while (resultSet.next()) {
                        missing.add(new MissingForeignKey(
                                resultSet.getString(1), resultSet.getString(2), resultSet.getString(3)));
                    }
                }
                String sql = captureSql(meter);
                Map<String, Object> data = new LinkedHashMap<>();
                data.put("fkStep", "find-missing");
                data.put("missingCount", missing.size());
                data.put(
                        "missing",
                        missing.stream()
                                .map(row -> Map.of(
                                        "table", row.table(),
                                        "constraint", row.constraint(),
                                        "columns", row.columns()))
                                .toList());
                if (sql != null) {
                    data.put("sql", sql);
                }
                Step step = new Step(TraceText.get("fk04.step.findMissing", missing.size()), Map.copyOf(data));
                return new Observation(List.of(step), null, null, List.copyOf(missing));
            });
        }

        private DeleteResult deleteOne(Connection connection) throws SQLException {
            return deleteAndMeasure(connection, DELETE_ONE, SINGLE_PARENT_ID, null);
        }

        private DeleteResult deleteBatch(Connection connection) throws SQLException {
            return deleteAndMeasure(connection, DELETE_RANGE, BATCH_FIRST_PARENT_ID, BATCH_LAST_PARENT_ID);
        }

        private DeleteResult deleteAndMeasure(Connection connection, String deleteSql, long firstId, Long lastId)
                throws SQLException {
            FkIndexSqlCapture.Meter meter = sqlCapture.start();
            ScanCounters before = readChildCounters(connection);
            int deleted;
            try (PreparedStatement statement = connection.prepareStatement(deleteSql)) {
                statement.setLong(1, firstId);
                if (lastId != null) {
                    statement.setLong(2, lastId);
                }
                deleted = statement.executeUpdate();
            }
            ScanCounters after = readChildCounters(connection);
            String sql = captureSql(meter);
            return new DeleteResult(
                    (int) before.seqScan(),
                    (int) after.seqScan(),
                    (int) before.idxScan(),
                    (int) after.idxScan(),
                    deleted,
                    sql);
        }

        /** Reads the child table counters of the current transaction; a missing row or null counts as 0. */
        private static ScanCounters readChildCounters(Connection connection) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(READ_CHILD_COUNTERS);
                    ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return new ScanCounters(0, 0);
                }
                long seqScan = resultSet.getLong(1);
                if (resultSet.wasNull()) {
                    seqScan = 0;
                }
                long idxScan = resultSet.getLong(2);
                if (resultSet.wasNull()) {
                    idxScan = 0;
                }
                return new ScanCounters(seqScan, idxScan);
            }
        }

        private Step createIndex(Connection connection, String indexName) throws SQLException {
            FkIndexSqlCapture.Meter meter = sqlCapture.start();
            try (Statement statement = connection.createStatement()) {
                statement.execute(String.format(CREATE_INDEX_TEMPLATE, indexName));
            }
            String sql = captureSql(meter);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("fkStep", "create-index");
            if (sql != null) {
                data.put("sql", sql);
            }
            data.put("indexName", indexName);
            return new Step(TraceText.get("fk04.step.createIndex", indexName), Map.copyOf(data));
        }

        private String captureSql(FkIndexSqlCapture.Meter meter) {
            List<String> statements = meter.statements().stream()
                    .filter(FkIndexLabServiceImpl::isLabStatement)
                    .toList();
            return statements.isEmpty() ? null : String.join("\n", statements);
        }

        private static Map<String, Object> deleteData(String step, DeleteResult result, String indexName) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("fkStep", step);
            if (indexName != null) {
                data.put("indexName", indexName);
            }
            data.put("childTable", CHILD_TABLE);
            data.put("seqScanBefore", result.seqScanBefore());
            data.put("seqScanAfter", result.seqScanAfter());
            data.put("seqScanDelta", result.seqScanDelta());
            data.put("idxScanBefore", result.idxScanBefore());
            data.put("idxScanAfter", result.idxScanAfter());
            data.put("idxScanDelta", result.idxScanDelta());
            data.put("deletedRows", result.deletedRows());
            if (result.sql() != null) {
                data.put("sql", result.sql());
            }
            return Map.copyOf(data);
        }

        private static void rollbackQuietly(Connection connection) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // The failed statement may already have aborted the transaction; the finally block resets the
                // connection.
            }
        }
    }
}
