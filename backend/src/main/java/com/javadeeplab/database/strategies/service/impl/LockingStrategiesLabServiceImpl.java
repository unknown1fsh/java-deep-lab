package com.javadeeplab.database.strategies.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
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

import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult;
import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult.Calculation;
import com.javadeeplab.database.strategies.model.LockingStrategiesExperiment;
import com.javadeeplab.database.strategies.service.LockingStrategiesLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs the same lost-update race on PostgreSQL under eight locking strategies, all on one thread with two JDBC
 * connections A and B taken from the application {@link DataSource}. Every strategy gets a fresh UUID run id, seeds one
 * {@code lab_lk_stock} row (product {@code widget}, stock 10, version 0) and deletes its own rows in a finally block.
 * Transaction A buys 3 and transaction B buys 4; in the read-then-write strategies both read stock 10 before either
 * writes. Nothing waits on a lock: {@code pessimistic-nowait} uses {@code SELECT ... FOR UPDATE NOWAIT} (SQLSTATE
 * 55P03), {@code repeatable-read} and {@code serializable} let PostgreSQL abort B's UPDATE of the concurrently committed
 * row with SQLSTATE 40001 and {@code advisory-lock} makes B's {@code pg_try_advisory_xact_lock} return false, so B
 * writes nothing. {@code no-lock} shows the lost update (final stock 6), {@code atomic-update} lets the database
 * subtract in place (final stock 3), {@code optimistic-version} rejects B's stale versioned UPDATE (final stock 7) and
 * {@code optimistic-retry} re-reads and retries (final stock 3). Both connections are always closed (try-with-resources),
 * rolled back and restored to their original isolation level and auto-commit mode. The SQL each step ran is captured
 * from the trace SQL events. One OBSERVED note is recorded per step, plus a cleanup note and a final checked note with
 * {@code data.calculations}; {@link LockingStrategiesExperiment#COMPARE} runs the eight strategies and reports
 * {@code <slug> final stock} and {@code <slug> B outcome} rows for each of them.
 */
@Service
public class LockingStrategiesLabServiceImpl implements LockingStrategiesLabService {

    static final String INSERT_RETURNING_ID =
            "INSERT INTO lab_lk_stock (run_id, product, stock) VALUES (?, ?, ?) RETURNING id";
    static final String SELECT_FINAL_STOCK = "SELECT stock FROM lab_lk_stock WHERE id = ?";
    static final String DELETE_RUN = "DELETE FROM lab_lk_stock WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_lk_stock WHERE run_id = ?";

    static final String SELECT_STOCK = "SELECT stock FROM lab_lk_stock WHERE id = ?";
    static final String SELECT_STOCK_VERSION = "SELECT stock, version FROM lab_lk_stock WHERE id = ?";
    static final String SELECT_FOR_UPDATE = "SELECT stock, version FROM lab_lk_stock WHERE id = ? FOR UPDATE";
    static final String SELECT_FOR_UPDATE_NOWAIT =
            "SELECT stock, version FROM lab_lk_stock WHERE id = ? FOR UPDATE NOWAIT";
    static final String UPDATE_STOCK = "UPDATE lab_lk_stock SET stock = ? WHERE id = ?";
    static final String ATOMIC_UPDATE = "UPDATE lab_lk_stock SET stock = stock - ? WHERE run_id = ? AND stock >= ?";
    static final String VERSIONED_UPDATE =
            "UPDATE lab_lk_stock SET stock = ?, version = version + 1 WHERE id = ? AND version = ?";
    static final String TRY_ADVISORY_LOCK = "SELECT pg_try_advisory_xact_lock(?)";

    static final String PRODUCT = "widget";
    static final int INITIAL_STOCK = 10;
    static final int A_TAKE = 3;
    static final int B_TAKE = 4;
    static final String COMMITTED = "committed";
    static final String REJECTED = "rejected";
    static final String NO_SQLSTATE = "none";
    static final String LOCK_NOT_AVAILABLE = "55P03";
    static final String SERIALIZATION_FAILURE = "40001";

    static final List<LockingStrategiesExperiment> STRATEGIES = List.of(
            LockingStrategiesExperiment.NO_LOCK,
            LockingStrategiesExperiment.ATOMIC_UPDATE,
            LockingStrategiesExperiment.OPTIMISTIC_VERSION,
            LockingStrategiesExperiment.OPTIMISTIC_RETRY,
            LockingStrategiesExperiment.PESSIMISTIC_NOWAIT,
            LockingStrategiesExperiment.REPEATABLE_READ,
            LockingStrategiesExperiment.SERIALIZABLE,
            LockingStrategiesExperiment.ADVISORY_LOCK);

    private static final String CLASS_NAME = LockingStrategiesLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public LockingStrategiesLabServiceImpl(
            DataSource dataSource,
            JdbcTemplate jdbcTemplate,
            TraceRecorder recorder,
            LockingStrategiesSqlCapture sqlCapture) {
        this(jdbcTemplate, recorder, new JdbcExperimentRunner(dataSource, sqlCapture));
    }

    LockingStrategiesLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public LockingStrategiesLabResult run(LockingStrategiesExperiment experiment) {
        if (experiment == LockingStrategiesExperiment.COMPARE) {
            return compare();
        }
        return runSingle(experiment);
    }

    /**
     * Runs all eight strategies one after another, each through the same per-strategy path (its own run id, seed,
     * connections, trace notes and cleanup), and returns two comparison rows per strategy: {@code <slug> final stock}
     * and {@code <slug> B outcome}.
     */
    private LockingStrategiesLabResult compare() {
        List<Calculation> comparison = new ArrayList<>();
        for (LockingStrategiesExperiment strategy : STRATEGIES) {
            LockingStrategiesLabResult result = runSingle(strategy);
            String slug = strategy.slug();
            comparison.add(prefixed(slug, result.calculations(), "final stock"));
            comparison.add(prefixed(slug, result.calculations(), "B outcome"));
        }
        List<Calculation> calculations = List.copyOf(comparison);
        recordChecked("compare", "compare", "lk03.explain.compare", calculations);
        return new LockingStrategiesLabResult(LockingStrategiesExperiment.COMPARE.slug(), calculations);
    }

    private LockingStrategiesLabResult runSingle(LockingStrategiesExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        int finalStock;
        try {
            long id = seed(runId);
            observation = runner.run(experiment, runId, id);
            finalStock = readFinalStock(id);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("lk03.step.explanation");
        for (Step step : observation.steps()) {
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, step.title())
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(stepExplanation)
                    .status(TraceStatus.SUCCESS)
                    .data(noteData(step)));
        }
        recorder.record(TraceRecorder.event(
                        EventType.NOTE, Layer.SERVICE, TraceText.get("lk03.step.cleanup", rowsLeftAfterCleanup))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(stepExplanation)
                .status(TraceStatus.SUCCESS)
                .data(Map.of("lockingStrategiesStep", "cleanup", "rowsLeftAfterCleanup", rowsLeftAfterCleanup)));

        List<Calculation> calculations = calculations(experiment, observation, finalStock, rowsLeftAfterCleanup);
        recordChecked(slug, methodName, "lk03.explain." + slug, calculations);
        return new LockingStrategiesLabResult(slug, calculations);
    }

    private void recordChecked(String slug, String methodName, String explanationKey, List<Calculation> calculations) {
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("lk03.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get(explanationKey))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(LockingStrategiesLabServiceImpl::asMap)
                                .toList())));
    }

    private static Map<String, Object> noteData(Step step) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("lockingStrategiesStep", step.actor());
        data.putAll(step.data());
        return Map.copyOf(data);
    }

    /** Seeds this run id's one row with an auto-commit INSERT ... RETURNING id and returns its generated id. */
    private long seed(UUID runId) {
        Long id = jdbcTemplate.queryForObject(INSERT_RETURNING_ID, Long.class, runId, PRODUCT, INITIAL_STOCK);
        if (id == null) {
            throw new IllegalStateException("Seeding lab_lk_stock returned no id");
        }
        return id;
    }

    private int readFinalStock(long id) {
        Integer stock = jdbcTemplate.queryForObject(SELECT_FINAL_STOCK, Integer.class, id);
        if (stock == null) {
            throw new IllegalStateException("Stock row " + id + " was not found");
        }
        return stock;
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case NO_LOCK -> "noLock";
            case ATOMIC_UPDATE -> "atomicUpdate";
            case OPTIMISTIC_VERSION -> "optimisticVersion";
            case OPTIMISTIC_RETRY -> "optimisticRetry";
            case PESSIMISTIC_NOWAIT -> "pessimisticNowait";
            case REPEATABLE_READ -> "repeatableRead";
            case SERIALIZABLE -> "serializable";
            case ADVISORY_LOCK -> "advisoryLock";
            case COMPARE -> "compare";
        };
    }

    static int isolationLevel(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case NO_LOCK, ATOMIC_UPDATE, OPTIMISTIC_VERSION, OPTIMISTIC_RETRY, PESSIMISTIC_NOWAIT, ADVISORY_LOCK ->
                Connection.TRANSACTION_READ_COMMITTED;
            case REPEATABLE_READ -> Connection.TRANSACTION_REPEATABLE_READ;
            case SERIALIZABLE -> Connection.TRANSACTION_SERIALIZABLE;
            case COMPARE ->
                throw new IllegalArgumentException("compare runs every strategy with its own isolation level");
        };
    }

    static String isolationName(int level) {
        return switch (level) {
            case Connection.TRANSACTION_READ_UNCOMMITTED -> "READ UNCOMMITTED";
            case Connection.TRANSACTION_READ_COMMITTED -> "READ COMMITTED";
            case Connection.TRANSACTION_REPEATABLE_READ -> "REPEATABLE READ";
            case Connection.TRANSACTION_SERIALIZABLE -> "SERIALIZABLE";
            default -> "UNKNOWN";
        };
    }

    static int expectedFinalStock(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case NO_LOCK -> INITIAL_STOCK - B_TAKE;
            case ATOMIC_UPDATE, OPTIMISTIC_RETRY -> INITIAL_STOCK - A_TAKE - B_TAKE;
            case OPTIMISTIC_VERSION, PESSIMISTIC_NOWAIT, REPEATABLE_READ, SERIALIZABLE, ADVISORY_LOCK ->
                INITIAL_STOCK - A_TAKE;
            case COMPARE -> throw new IllegalArgumentException("compare has no single final stock");
        };
    }

    static String expectedBOutcome(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case NO_LOCK, ATOMIC_UPDATE, OPTIMISTIC_RETRY -> COMMITTED;
            case OPTIMISTIC_VERSION, PESSIMISTIC_NOWAIT, REPEATABLE_READ, SERIALIZABLE, ADVISORY_LOCK -> REJECTED;
            case COMPARE -> throw new IllegalArgumentException("compare has no single B outcome");
        };
    }

    static String expectedBSqlState(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case PESSIMISTIC_NOWAIT -> LOCK_NOT_AVAILABLE;
            case REPEATABLE_READ, SERIALIZABLE -> SERIALIZATION_FAILURE;
            case NO_LOCK, ATOMIC_UPDATE, OPTIMISTIC_VERSION, OPTIMISTIC_RETRY, ADVISORY_LOCK -> NO_SQLSTATE;
            case COMPARE -> throw new IllegalArgumentException("compare has no single B SQLSTATE");
        };
    }

    static boolean expectedLostUpdate(LockingStrategiesExperiment experiment) {
        return experiment == LockingStrategiesExperiment.NO_LOCK;
    }

    static int expectedBRetries(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case OPTIMISTIC_RETRY -> 1;
            case NO_LOCK,
                    ATOMIC_UPDATE,
                    OPTIMISTIC_VERSION,
                    PESSIMISTIC_NOWAIT,
                    REPEATABLE_READ,
                    SERIALIZABLE,
                    ADVISORY_LOCK -> 0;
            case COMPARE -> throw new IllegalArgumentException("compare has no single retry count");
        };
    }

    static int expectedBRowsUpdated(LockingStrategiesExperiment experiment) {
        return switch (experiment) {
            case NO_LOCK, ATOMIC_UPDATE, OPTIMISTIC_RETRY -> 1;
            case OPTIMISTIC_VERSION, PESSIMISTIC_NOWAIT, REPEATABLE_READ, SERIALIZABLE, ADVISORY_LOCK -> 0;
            case COMPARE -> throw new IllegalArgumentException("compare has no single updated row count");
        };
    }

    /**
     * A lost update happened when B committed but the final stock is not both takes subtracted from the initial stock,
     * which is the final stock read from the database after all transactions ended.
     */
    static boolean lostUpdate(Observation observed, int finalStock) {
        return COMMITTED.equals(observed.bOutcome()) && finalStock != INITIAL_STOCK - A_TAKE - B_TAKE;
    }

    /**
     * Builds the checked facts for one strategy from the real final row and what B observed. The expected values are
     * PostgreSQL's documented locking behaviour, hard-coded per experiment; every row is exact only when the observed
     * value equals the expected one.
     */
    static List<Calculation> calculations(
            LockingStrategiesExperiment experiment, Observation observed, int finalStock, int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(number("final stock", finalStock, expectedFinalStock(experiment)));
        calculations.add(text("B outcome", observed.bOutcome(), expectedBOutcome(experiment)));
        calculations.add(text("B SQLSTATE", observed.bSqlState(), expectedBSqlState(experiment)));
        calculations.add(bool("lost update", lostUpdate(observed, finalStock), expectedLostUpdate(experiment)));
        calculations.add(number("B retries", observed.bRetries(), expectedBRetries(experiment)));
        calculations.add(number("rows updated by B", observed.bRowsUpdated(), expectedBRowsUpdated(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    /** Copies one named row of a strategy's calculations with its expression prefixed by the strategy slug. */
    private static Calculation prefixed(String slug, List<Calculation> calculations, String expression) {
        Calculation row = calculations.stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() ->
                        new IllegalStateException("Strategy " + slug + " reported no calculation named " + expression));
        return new Calculation(slug + " " + expression, row.type(), row.value(), row.expected(), row.exact());
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean isLabStatement(String sql) {
        String normalized = normalizeSql(sql);
        return normalized.contains("lab_lk_stock") || normalized.contains("pg_try_advisory_xact_lock");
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

    /** Runs one strategy against PostgreSQL and returns what it observed before the fresh final query. */
    interface ExperimentRunner {

        Observation run(LockingStrategiesExperiment experiment, UUID runId, long id);
    }

    /** One observed step: the transaction that acted, its localized title and extra note data. */
    record Step(String actor, String title, Map<String, Object> data) {}

    /**
     * What one strategy observed: B's outcome ({@code committed} or {@code rejected}), the SQLSTATE of B's failure (or
     * {@code none}), how many times B retried after its first attempt, how many rows B updated in total and the recorded
     * steps.
     */
    record Observation(String bOutcome, String bSqlState, int bRetries, int bRowsUpdated, List<Step> steps) {}

    /** A stock row as read on a connection: its stock and version columns. */
    private record Row(int stock, long version) {}

    /** Opens A and B from the application DataSource and steps one strategy on one thread. */
    private static final class JdbcExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;
        private final LockingStrategiesSqlCapture sqlCapture;

        private JdbcExperimentRunner(DataSource dataSource, LockingStrategiesSqlCapture sqlCapture) {
            this.dataSource = dataSource;
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(LockingStrategiesExperiment experiment, UUID runId, long id) {
            try (Connection a = dataSource.getConnection();
                    Connection b = dataSource.getConnection()) {
                int originalA = a.getTransactionIsolation();
                int originalB = b.getTransactionIsolation();
                try {
                    int level = isolationLevel(experiment);
                    a.setTransactionIsolation(level);
                    a.setAutoCommit(false);
                    b.setTransactionIsolation(level);
                    b.setAutoCommit(false);
                    return switch (experiment) {
                        case NO_LOCK -> noLock(a, b, id);
                        case ATOMIC_UPDATE -> atomicUpdate(a, b, runId);
                        case OPTIMISTIC_VERSION -> optimisticVersion(a, b, id);
                        case OPTIMISTIC_RETRY -> optimisticRetry(a, b, id);
                        case PESSIMISTIC_NOWAIT -> pessimisticNowait(a, b, id);
                        case REPEATABLE_READ, SERIALIZABLE -> snapshotConflict(a, b, id);
                        case ADVISORY_LOCK -> advisoryLock(a, b, runId, id);
                        case COMPARE -> throw new IllegalArgumentException("compare is run strategy by strategy");
                    };
                } finally {
                    reset(a, originalA);
                    reset(b, originalB);
                }
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Locking strategy " + experiment.slug() + " failed with SQLSTATE " + sqlState(failure),
                        failure);
            }
        }

        private static void reset(Connection connection, int originalIsolation) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // A failed COMMIT may already have ended the transaction; the connection is closed next.
            }
            try {
                connection.setAutoCommit(true);
            } catch (SQLException ignored) {
                // Best effort; HikariCP resets connection state when the connection returns to the pool.
            }
            try {
                connection.setTransactionIsolation(originalIsolation);
            } catch (SQLException ignored) {
                // Best effort; the connection is closed next.
            }
        }

        /** Both read stock 10 under READ COMMITTED, A writes 7 and commits, then B writes 6 from its stale read. */
        private Observation noLock(Connection a, Connection b, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            LockingStrategiesSqlCapture.Meter aReadMeter = sqlCapture.start();
            int aRead = readStock(a, id);
            steps.add(step(
                    "A", TraceText.get("lk03.step.read", "A", aRead), captureSql(aReadMeter), Map.of("stock", aRead)));

            LockingStrategiesSqlCapture.Meter bReadMeter = sqlCapture.start();
            int bRead = readStock(b, id);
            steps.add(step(
                    "B", TraceText.get("lk03.step.read", "B", bRead), captureSql(bReadMeter), Map.of("stock", bRead)));

            int aWritten = aRead - A_TAKE;
            LockingStrategiesSqlCapture.Meter aWriteMeter = sqlCapture.start();
            updateStock(a, id, aWritten);
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.writeCommit", "A", aWritten),
                    captureSql(aWriteMeter),
                    Map.of("stock", aWritten)));

            int bWritten = bRead - B_TAKE;
            LockingStrategiesSqlCapture.Meter bWriteMeter = sqlCapture.start();
            int bRows = updateStock(b, id, bWritten);
            b.commit();
            String bSql = captureSql(bWriteMeter);
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.writeCommit", "B", bWritten),
                    bSql,
                    Map.of("stock", bWritten, "rowsUpdated", bRows, "outcome", COMMITTED)));
            return new Observation(COMMITTED, NO_SQLSTATE, 0, bRows, List.copyOf(steps));
        }

        /** Each transaction lets PostgreSQL subtract in place with a guarded atomic UPDATE, A then B. */
        private Observation atomicUpdate(Connection a, Connection b, UUID runId) throws SQLException {
            List<Step> steps = new ArrayList<>();
            LockingStrategiesSqlCapture.Meter aMeter = sqlCapture.start();
            int aRows = atomicUpdate(a, runId, A_TAKE);
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.atomicUpdate", "A", A_TAKE, aRows),
                    captureSql(aMeter),
                    Map.of("rowsUpdated", aRows, "take", A_TAKE)));

            LockingStrategiesSqlCapture.Meter bMeter = sqlCapture.start();
            int bRows = atomicUpdate(b, runId, B_TAKE);
            b.commit();
            String bSql = captureSql(bMeter);
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.atomicUpdate", "B", B_TAKE, bRows),
                    bSql,
                    Map.of("rowsUpdated", bRows, "take", B_TAKE)));
            String outcome = bRows > 0 ? COMMITTED : REJECTED;
            return new Observation(outcome, NO_SQLSTATE, 0, bRows, List.copyOf(steps));
        }

        /** Both read stock 10 version 0; A's versioned UPDATE matches 1 row, B's stale one matches 0. */
        private Observation optimisticVersion(Connection a, Connection b, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            Row aRead = readVersioned(steps, a, id, "A");
            Row bRead = readVersioned(steps, b, id, "B");

            int aWritten = aRead.stock() - A_TAKE;
            LockingStrategiesSqlCapture.Meter aMeter = sqlCapture.start();
            int aRows = versionedUpdate(a, id, aWritten, aRead.version());
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.versionedWrite", "A", aRead.version(), aWritten, aRows),
                    captureSql(aMeter),
                    Map.of("rowsUpdated", aRows, "stock", aWritten)));

            int bWritten = bRead.stock() - B_TAKE;
            LockingStrategiesSqlCapture.Meter bMeter = sqlCapture.start();
            int bRows = versionedUpdate(b, id, bWritten, bRead.version());
            String bSql = captureSql(bMeter);
            if (bRows == 0) {
                b.rollback();
                steps.add(step(
                        "B",
                        TraceText.get("lk03.step.versionedRejected", "B", bRead.version(), bWritten, bRows),
                        bSql,
                        Map.of("rowsUpdated", bRows, "stock", bWritten, "outcome", REJECTED)));
                return new Observation(REJECTED, NO_SQLSTATE, 0, 0, List.copyOf(steps));
            }
            b.commit();
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.versionedWrite", "B", bRead.version(), bWritten, bRows),
                    bSql,
                    Map.of("rowsUpdated", bRows, "stock", bWritten, "outcome", COMMITTED)));
            return new Observation(COMMITTED, NO_SQLSTATE, 0, bRows, List.copyOf(steps));
        }

        /** Like optimistic-version, then B rolls back its 0-row attempt, re-reads the row and retries once. */
        private Observation optimisticRetry(Connection a, Connection b, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            Row aRead = readVersioned(steps, a, id, "A");
            Row bRead = readVersioned(steps, b, id, "B");

            int aWritten = aRead.stock() - A_TAKE;
            LockingStrategiesSqlCapture.Meter aMeter = sqlCapture.start();
            int aRows = versionedUpdate(a, id, aWritten, aRead.version());
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.versionedWrite", "A", aRead.version(), aWritten, aRows),
                    captureSql(aMeter),
                    Map.of("rowsUpdated", aRows, "stock", aWritten)));

            int bWritten = bRead.stock() - B_TAKE;
            LockingStrategiesSqlCapture.Meter firstMeter = sqlCapture.start();
            int firstRows = versionedUpdate(b, id, bWritten, bRead.version());
            String firstSql = captureSql(firstMeter);
            b.rollback();
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.versionedRejected", "B", bRead.version(), bWritten, firstRows),
                    firstSql,
                    Map.of("rowsUpdated", firstRows, "stock", bWritten, "outcome", REJECTED)));

            LockingStrategiesSqlCapture.Meter rereadMeter = sqlCapture.start();
            Row reread = readStockVersion(b, id);
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.reread", "B", reread.stock(), reread.version()),
                    captureSql(rereadMeter),
                    Map.of("stock", reread.stock(), "version", reread.version())));
            int retryWritten = reread.stock() - B_TAKE;
            LockingStrategiesSqlCapture.Meter retryMeter = sqlCapture.start();
            int retryRows = versionedUpdate(b, id, retryWritten, reread.version());
            String retrySql = captureSql(retryMeter);
            if (retryRows == 0) {
                b.rollback();
                steps.add(step(
                        "B",
                        TraceText.get("lk03.step.retryRejected", "B", reread.version(), retryWritten, retryRows),
                        retrySql,
                        Map.of("rowsUpdated", retryRows, "stock", retryWritten, "outcome", REJECTED, "retries", 1)));
                return new Observation(REJECTED, NO_SQLSTATE, 1, firstRows + retryRows, List.copyOf(steps));
            }
            b.commit();
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.retryCommit", "B", reread.version(), retryWritten, retryRows),
                    retrySql,
                    Map.of("rowsUpdated", retryRows, "stock", retryWritten, "outcome", COMMITTED, "retries", 1)));
            return new Observation(COMMITTED, NO_SQLSTATE, 1, firstRows + retryRows, List.copyOf(steps));
        }

        /** A holds the row with FOR UPDATE; B's FOR UPDATE NOWAIT fails at once with 55P03 and rolls back. */
        private Observation pessimisticNowait(Connection a, Connection b, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            LockingStrategiesSqlCapture.Meter aMeter = sqlCapture.start();
            Row aRead = readForUpdate(a, id, SELECT_FOR_UPDATE);
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.forUpdate", "A", aRead.stock()),
                    captureSql(aMeter),
                    Map.of("stock", aRead.stock())));

            LockingStrategiesSqlCapture.Meter bMeter = sqlCapture.start();
            String state = NO_SQLSTATE;
            boolean bLocked = false;
            try {
                readForUpdate(b, id, SELECT_FOR_UPDATE_NOWAIT);
                bLocked = true;
            } catch (SQLException failure) {
                state = sqlState(failure);
            }
            String bSql = captureSql(bMeter);
            rollbackQuietly(b);
            if (bLocked) {
                steps.add(step(
                        "B",
                        TraceText.get("lk03.step.nowaitAcquired", "B"),
                        bSql,
                        Map.of("sqlState", NO_SQLSTATE, "outcome", REJECTED)));
            } else {
                steps.add(step(
                        "B",
                        TraceText.get("lk03.step.nowaitFailed", "B", state),
                        bSql,
                        Map.of("sqlState", state, "outcome", REJECTED)));
            }

            int aWritten = aRead.stock() - A_TAKE;
            LockingStrategiesSqlCapture.Meter aWriteMeter = sqlCapture.start();
            updateStock(a, id, aWritten);
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.writeCommit", "A", aWritten),
                    captureSql(aWriteMeter),
                    Map.of("stock", aWritten)));
            return new Observation(REJECTED, bLocked ? NO_SQLSTATE : state, 0, 0, List.copyOf(steps));
        }

        /**
         * Both transactions run at REPEATABLE READ (or SERIALIZABLE), read stock 10, A updates to 7 and commits, then
         * B's UPDATE of the concurrently committed row fails with SQLSTATE 40001 and B rolls back. A already committed
         * before B's UPDATE runs, so B never waits on a lock.
         */
        private Observation snapshotConflict(Connection a, Connection b, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            steps.add(new Step(
                    "A", TraceText.get("lk03.step.begin", "A", isolationName(a.getTransactionIsolation())), Map.of()));
            steps.add(new Step(
                    "B", TraceText.get("lk03.step.begin", "B", isolationName(b.getTransactionIsolation())), Map.of()));

            LockingStrategiesSqlCapture.Meter aReadMeter = sqlCapture.start();
            int aRead = readStock(a, id);
            steps.add(step(
                    "A", TraceText.get("lk03.step.read", "A", aRead), captureSql(aReadMeter), Map.of("stock", aRead)));

            LockingStrategiesSqlCapture.Meter bReadMeter = sqlCapture.start();
            int bRead = readStock(b, id);
            steps.add(step(
                    "B", TraceText.get("lk03.step.read", "B", bRead), captureSql(bReadMeter), Map.of("stock", bRead)));

            int aWritten = aRead - A_TAKE;
            LockingStrategiesSqlCapture.Meter aWriteMeter = sqlCapture.start();
            updateStock(a, id, aWritten);
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.writeCommit", "A", aWritten),
                    captureSql(aWriteMeter),
                    Map.of("stock", aWritten)));

            int bWritten = bRead - B_TAKE;
            LockingStrategiesSqlCapture.Meter bWriteMeter = sqlCapture.start();
            String state = NO_SQLSTATE;
            int bRows = 0;
            try {
                bRows = updateStock(b, id, bWritten);
            } catch (SQLException failure) {
                state = sqlState(failure);
            }
            String bSql = captureSql(bWriteMeter);
            if (NO_SQLSTATE.equals(state)) {
                b.commit();
                steps.add(step(
                        "B",
                        TraceText.get("lk03.step.writeCommit", "B", bWritten),
                        bSql,
                        Map.of("stock", bWritten, "rowsUpdated", bRows, "outcome", COMMITTED)));
                return new Observation(COMMITTED, NO_SQLSTATE, 0, bRows, List.copyOf(steps));
            }
            rollbackQuietly(b);
            steps.add(step(
                    "B",
                    TraceText.get("lk03.step.updateFailed", "B", state),
                    bSql,
                    Map.of("sqlState", state, "outcome", REJECTED)));
            return new Observation(REJECTED, state, 0, 0, List.copyOf(steps));
        }

        /** A takes the transaction advisory lock derived from the run id; B's try returns false and writes nothing. */
        private Observation advisoryLock(Connection a, Connection b, UUID runId, long id) throws SQLException {
            List<Step> steps = new ArrayList<>();
            long key = runId.getMostSignificantBits();

            LockingStrategiesSqlCapture.Meter aMeter = sqlCapture.start();
            boolean aAcquired = tryAdvisoryLock(a, key);
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.advisory", "A", key, aAcquired),
                    captureSql(aMeter),
                    Map.of("acquired", aAcquired, "key", key)));

            LockingStrategiesSqlCapture.Meter bMeter = sqlCapture.start();
            boolean bAcquired = tryAdvisoryLock(b, key);
            String bSql = captureSql(bMeter);
            rollbackQuietly(b);
            String bTitle = bAcquired
                    ? TraceText.get("lk03.step.advisory", "B", key, true)
                    : TraceText.get("lk03.step.advisoryRejected", "B", key);
            steps.add(step("B", bTitle, bSql, Map.of("acquired", bAcquired, "key", key, "outcome", REJECTED)));

            int aWritten = INITIAL_STOCK - A_TAKE;
            LockingStrategiesSqlCapture.Meter aWriteMeter = sqlCapture.start();
            updateStock(a, id, aWritten);
            a.commit();
            steps.add(step(
                    "A",
                    TraceText.get("lk03.step.writeCommit", "A", aWritten),
                    captureSql(aWriteMeter),
                    Map.of("stock", aWritten)));
            return new Observation(REJECTED, NO_SQLSTATE, 0, 0, List.copyOf(steps));
        }

        /** Reads stock and version on a connection and records the localized step. */
        private Row readVersioned(List<Step> steps, Connection connection, long id, String actor) throws SQLException {
            LockingStrategiesSqlCapture.Meter meter = sqlCapture.start();
            Row row = readStockVersion(connection, id);
            steps.add(step(
                    actor,
                    TraceText.get("lk03.step.readVersion", actor, row.stock(), row.version()),
                    captureSql(meter),
                    Map.of("stock", row.stock(), "version", row.version())));
            return row;
        }

        private String captureSql(LockingStrategiesSqlCapture.Meter meter) {
            List<String> statements = meter.statements().stream()
                    .filter(LockingStrategiesLabServiceImpl::isLabStatement)
                    .toList();
            return statements.isEmpty() ? null : String.join("\n", statements);
        }

        private static Step step(String actor, String title, String sql, Map<String, Object> extra) {
            Map<String, Object> data = new LinkedHashMap<>();
            if (sql != null) {
                data.put("sql", sql);
            }
            data.putAll(extra);
            return new Step(actor, title, Map.copyOf(data));
        }

        private static int readStock(Connection connection, long id) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(SELECT_STOCK)) {
                statement.setLong(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalStateException("Stock row " + id + " was not found");
                    }
                    return resultSet.getInt(1);
                }
            }
        }

        private static Row readStockVersion(Connection connection, long id) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(SELECT_STOCK_VERSION)) {
                statement.setLong(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalStateException("Stock row " + id + " was not found");
                    }
                    return new Row(resultSet.getInt(1), resultSet.getLong(2));
                }
            }
        }

        private static Row readForUpdate(Connection connection, long id, String sql) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setLong(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalStateException("Stock row " + id + " was not found");
                    }
                    return new Row(resultSet.getInt(1), resultSet.getLong(2));
                }
            }
        }

        private static int updateStock(Connection connection, long id, int stock) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(UPDATE_STOCK)) {
                statement.setInt(1, stock);
                statement.setLong(2, id);
                return statement.executeUpdate();
            }
        }

        private static int atomicUpdate(Connection connection, UUID runId, int take) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(ATOMIC_UPDATE)) {
                statement.setInt(1, take);
                statement.setObject(2, runId);
                statement.setInt(3, take);
                return statement.executeUpdate();
            }
        }

        private static int versionedUpdate(Connection connection, long id, int stock, long version)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(VERSIONED_UPDATE)) {
                statement.setInt(1, stock);
                statement.setLong(2, id);
                statement.setLong(3, version);
                return statement.executeUpdate();
            }
        }

        private static boolean tryAdvisoryLock(Connection connection, long key) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(TRY_ADVISORY_LOCK)) {
                statement.setLong(1, key);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getBoolean(1);
                }
            }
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
