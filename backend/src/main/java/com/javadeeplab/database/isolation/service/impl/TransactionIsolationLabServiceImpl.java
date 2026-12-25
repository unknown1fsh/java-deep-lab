package com.javadeeplab.database.isolation.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult;
import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult.Calculation;
import com.javadeeplab.database.isolation.model.TransactionIsolationExperiment;
import com.javadeeplab.database.isolation.service.TransactionIsolationLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one transaction isolation experiment against PostgreSQL MVCC with two JDBC connections, A and B, from the
 * application {@link DataSource}. Each run seeds rows in {@code lab_iso_account} under a fresh UUID run id with
 * auto-commit statements, sets {@code autoCommit(false)} and the experiment isolation level on both connections and
 * interleaves their steps in a fixed order on one thread: there are no threads and no latches, and B never waits for a
 * row lock held by A because A commits or rolls back before B touches a row that A changed. In a finally block both
 * connections are rolled back, restored to their original isolation level and auto-commit mode and closed
 * (try-with-resources), and the run id rows are deleted. One OBSERVED note is recorded per step, plus a final checked
 * note with {@code data.calculations}; the expected values are PostgreSQL's documented isolation semantics, hard-coded
 * per experiment.
 */
@Service
public class TransactionIsolationLabServiceImpl implements TransactionIsolationLabService {

    static final String INSERT_ROW =
            "INSERT INTO lab_iso_account (run_id, owner, balance, on_call) VALUES (?, ?, ?, ?)";
    static final String SELECT_BALANCE = "SELECT balance FROM lab_iso_account WHERE run_id = ? AND owner = ?";
    static final String UPDATE_BALANCE = "UPDATE lab_iso_account SET balance = ? WHERE run_id = ? AND owner = ?";
    static final String COUNT_ABOVE = "SELECT count(*) FROM lab_iso_account WHERE run_id = ? AND balance > ?";
    static final String COUNT_ON_CALL = "SELECT count(*) FROM lab_iso_account WHERE run_id = ? AND on_call = true";
    static final String UPDATE_ON_CALL = "UPDATE lab_iso_account SET on_call = false WHERE run_id = ? AND owner = ?";
    static final String DELETE_RUN = "DELETE FROM lab_iso_account WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_iso_account WHERE run_id = ?";

    static final String NO_SQLSTATE = "none";
    static final String SERIALIZATION_FAILURE = "40001";

    static final String ALICE = "alice";
    static final String BOB = "bob";
    static final String CAROL = "carol";
    static final int INITIAL_BALANCE = 100;
    static final int SECOND_BALANCE = 80;
    static final int INSERTED_BALANCE = 60;
    static final int UNCOMMITTED_BALANCE = 500;
    static final int UPDATED_BALANCE = 200;
    static final int PHANTOM_THRESHOLD = 50;
    static final int PHANTOM_FIRST_COUNT = 2;
    static final int ON_CALL_COUNT = 2;
    static final int A_DEPOSIT = 10;
    static final int B_DEPOSIT = 20;

    private static final String CLASS_NAME = TransactionIsolationLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public TransactionIsolationLabServiceImpl(
            DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder) {
        this(jdbcTemplate, recorder, new JdbcExperimentRunner(dataSource));
    }

    TransactionIsolationLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public TransactionIsolationLabResult run(TransactionIsolationExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        try {
            seed(experiment, runId);
            observation = runner.run(experiment, runId);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("tx02.step.explanation");
        for (Step step : observation.steps()) {
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, step.title())
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(stepExplanation)
                    .status(TraceStatus.SUCCESS)
                    .data(Map.of("isolationStep", step.actor())));
        }

        List<Calculation> calculations = calculations(experiment, observation, rowsLeftAfterCleanup);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("tx02.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("tx02.explain." + slug))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(TransactionIsolationLabServiceImpl::asMap)
                                .toList())));
        return new TransactionIsolationLabResult(slug, calculations);
    }

    /** Seeds this run id's rows with separate auto-commit statements so every experiment starts from the same state. */
    private void seed(TransactionIsolationExperiment experiment, UUID runId) {
        switch (experiment) {
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    LOST_UPDATE_COMMITTED,
                    LOST_UPDATE_REPEATABLE -> jdbcTemplate.update(INSERT_ROW, runId, ALICE, INITIAL_BALANCE, false);
            case PHANTOM_READ_COMMITTED, PHANTOM_READ_REPEATABLE -> {
                jdbcTemplate.update(INSERT_ROW, runId, ALICE, INITIAL_BALANCE, false);
                jdbcTemplate.update(INSERT_ROW, runId, BOB, SECOND_BALANCE, false);
            }
            case WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> {
                jdbcTemplate.update(INSERT_ROW, runId, ALICE, INITIAL_BALANCE, true);
                jdbcTemplate.update(INSERT_ROW, runId, BOB, INITIAL_BALANCE, true);
            }
        }
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case DIRTY_READ -> "dirtyRead";
            case NON_REPEATABLE_READ_COMMITTED -> "nonRepeatableReadCommitted";
            case NON_REPEATABLE_READ_REPEATABLE -> "nonRepeatableReadRepeatable";
            case PHANTOM_READ_COMMITTED -> "phantomReadCommitted";
            case PHANTOM_READ_REPEATABLE -> "phantomReadRepeatable";
            case LOST_UPDATE_COMMITTED -> "lostUpdateCommitted";
            case LOST_UPDATE_REPEATABLE -> "lostUpdateRepeatable";
            case WRITE_SKEW_REPEATABLE -> "writeSkewRepeatable";
            case WRITE_SKEW_SERIALIZABLE -> "writeSkewSerializable";
        };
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

    static int aIsolationLevel(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case DIRTY_READ -> Connection.TRANSACTION_READ_UNCOMMITTED;
            case NON_REPEATABLE_READ_COMMITTED, PHANTOM_READ_COMMITTED, LOST_UPDATE_COMMITTED ->
                Connection.TRANSACTION_READ_COMMITTED;
            case NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_REPEATABLE,
                    LOST_UPDATE_REPEATABLE,
                    WRITE_SKEW_REPEATABLE -> Connection.TRANSACTION_REPEATABLE_READ;
            case WRITE_SKEW_SERIALIZABLE -> Connection.TRANSACTION_SERIALIZABLE;
        };
    }

    static int bIsolationLevel(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_COMMITTED,
                    PHANTOM_READ_REPEATABLE,
                    LOST_UPDATE_COMMITTED -> Connection.TRANSACTION_READ_COMMITTED;
            case LOST_UPDATE_REPEATABLE, WRITE_SKEW_REPEATABLE -> Connection.TRANSACTION_REPEATABLE_READ;
            case WRITE_SKEW_SERIALIZABLE -> Connection.TRANSACTION_SERIALIZABLE;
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

    static String expectedAIsolation(TransactionIsolationExperiment experiment) {
        return isolationName(aIsolationLevel(experiment));
    }

    static String expectedBIsolation(TransactionIsolationExperiment experiment) {
        return isolationName(bIsolationLevel(experiment));
    }

    static int expectedFirstRead(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    LOST_UPDATE_COMMITTED,
                    LOST_UPDATE_REPEATABLE -> INITIAL_BALANCE;
            case PHANTOM_READ_COMMITTED, PHANTOM_READ_REPEATABLE, WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE ->
                PHANTOM_FIRST_COUNT;
        };
    }

    static int expectedSecondRead(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case NON_REPEATABLE_READ_COMMITTED -> 200;
            case NON_REPEATABLE_READ_REPEATABLE -> 100;
            case PHANTOM_READ_COMMITTED -> 3;
            case PHANTOM_READ_REPEATABLE -> PHANTOM_FIRST_COUNT;
            case DIRTY_READ,
                    LOST_UPDATE_COMMITTED,
                    LOST_UPDATE_REPEATABLE,
                    WRITE_SKEW_REPEATABLE,
                    WRITE_SKEW_SERIALIZABLE -> 0;
        };
    }

    static int expectedBRead(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case LOST_UPDATE_COMMITTED, LOST_UPDATE_REPEATABLE -> INITIAL_BALANCE;
            case WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> ON_CALL_COUNT;
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_COMMITTED,
                    PHANTOM_READ_REPEATABLE -> 0;
        };
    }

    static int expectedFinalValue(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case LOST_UPDATE_COMMITTED -> INITIAL_BALANCE + B_DEPOSIT;
            case LOST_UPDATE_REPEATABLE -> INITIAL_BALANCE + A_DEPOSIT;
            case WRITE_SKEW_REPEATABLE -> 0;
            case WRITE_SKEW_SERIALIZABLE -> 1;
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_COMMITTED,
                    PHANTOM_READ_REPEATABLE -> 0;
        };
    }

    static boolean expectedAnomaly(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case DIRTY_READ,
                    NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_REPEATABLE,
                    LOST_UPDATE_REPEATABLE,
                    WRITE_SKEW_SERIALIZABLE -> false;
            case NON_REPEATABLE_READ_COMMITTED, PHANTOM_READ_COMMITTED, LOST_UPDATE_COMMITTED, WRITE_SKEW_REPEATABLE ->
                true;
        };
    }

    static String expectedSqlState(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case LOST_UPDATE_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> SERIALIZATION_FAILURE;
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    PHANTOM_READ_COMMITTED,
                    PHANTOM_READ_REPEATABLE,
                    LOST_UPDATE_COMMITTED,
                    WRITE_SKEW_REPEATABLE -> NO_SQLSTATE;
        };
    }

    /**
     * Builds the checked facts for one experiment. The expected values are PostgreSQL's documented isolation semantics,
     * hard-coded here; every row is exact only when the observed value equals the expected one.
     */
    static List<Calculation> calculations(
            TransactionIsolationExperiment experiment, Observation observed, int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(text("A isolation level", observed.aIsolation(), expectedAIsolation(experiment)));
        calculations.add(text("B isolation level", observed.bIsolation(), expectedBIsolation(experiment)));
        switch (experiment) {
            case DIRTY_READ -> calculations.add(number("A read", observed.firstRead(), expectedFirstRead(experiment)));
            case NON_REPEATABLE_READ_COMMITTED, NON_REPEATABLE_READ_REPEATABLE -> {
                calculations.add(number("A first read", observed.firstRead(), expectedFirstRead(experiment)));
                calculations.add(number("A second read", observed.secondRead(), expectedSecondRead(experiment)));
            }
            case PHANTOM_READ_COMMITTED, PHANTOM_READ_REPEATABLE -> {
                calculations.add(number("A first count", observed.firstRead(), expectedFirstRead(experiment)));
                calculations.add(number("A second count", observed.secondRead(), expectedSecondRead(experiment)));
            }
            case LOST_UPDATE_COMMITTED, LOST_UPDATE_REPEATABLE -> {
                calculations.add(number("A read", observed.firstRead(), expectedFirstRead(experiment)));
                calculations.add(number("B read", observed.bRead(), expectedBRead(experiment)));
                calculations.add(number("final balance", observed.finalValue(), expectedFinalValue(experiment)));
            }
            case WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> {
                calculations.add(number("A on-call count", observed.firstRead(), expectedFirstRead(experiment)));
                calculations.add(number("B on-call count", observed.bRead(), expectedBRead(experiment)));
                calculations.add(number("final on-call count", observed.finalValue(), expectedFinalValue(experiment)));
            }
        }
        calculations.add(bool("anomaly observed", observed.anomalyObserved(), expectedAnomaly(experiment)));
        calculations.add(text("SQLSTATE", observed.sqlState(), expectedSqlState(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    private static Calculation number(String expression, Integer value, int expected) {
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

    /** Runs one experiment on the two JDBC connections and returns what it observed. */
    interface ExperimentRunner {

        Observation run(TransactionIsolationExperiment experiment, UUID runId);
    }

    /** One observed step: the connection that ran it and the title shown in the trace. */
    record Step(String actor, String title) {}

    /**
     * What one experiment observed: both isolation levels as the connections reported them, A's first and optional
     * second read, B's optional read, the final value read after both transactions ended, whether the anomaly
     * happened, the SQLSTATE of B's failure ({@code none} when nothing failed) and the recorded steps.
     */
    record Observation(
            String aIsolation,
            String bIsolation,
            int firstRead,
            Integer secondRead,
            Integer bRead,
            int finalValue,
            boolean anomalyObserved,
            String sqlState,
            List<Step> steps) {}

    /** What one experiment body returns before the connections close and the observation is assembled. */
    private record Result(
            int firstRead,
            Integer secondRead,
            Integer bRead,
            int finalValue,
            boolean anomalyObserved,
            String sqlState,
            List<Step> steps) {}

    @FunctionalInterface
    private interface ExperimentBody {
        Result run(Connection a, Connection b, UUID runId, List<Step> steps) throws SQLException;
    }

    /** Opens connections A and B from the application DataSource and runs one experiment on one thread. */
    private static final class JdbcExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;

        private JdbcExperimentRunner(DataSource dataSource) {
            this.dataSource = dataSource;
        }

        @Override
        public Observation run(TransactionIsolationExperiment experiment, UUID runId) {
            try {
                return switch (experiment) {
                    case DIRTY_READ -> dirtyRead(runId);
                    case NON_REPEATABLE_READ_COMMITTED ->
                        nonRepeatableRead(runId, Connection.TRANSACTION_READ_COMMITTED);
                    case NON_REPEATABLE_READ_REPEATABLE ->
                        nonRepeatableRead(runId, Connection.TRANSACTION_REPEATABLE_READ);
                    case PHANTOM_READ_COMMITTED -> phantomRead(runId, Connection.TRANSACTION_READ_COMMITTED);
                    case PHANTOM_READ_REPEATABLE -> phantomRead(runId, Connection.TRANSACTION_REPEATABLE_READ);
                    case LOST_UPDATE_COMMITTED -> lostUpdate(runId, Connection.TRANSACTION_READ_COMMITTED);
                    case LOST_UPDATE_REPEATABLE -> lostUpdate(runId, Connection.TRANSACTION_REPEATABLE_READ);
                    case WRITE_SKEW_REPEATABLE -> writeSkew(runId, Connection.TRANSACTION_REPEATABLE_READ);
                    case WRITE_SKEW_SERIALIZABLE -> writeSkew(runId, Connection.TRANSACTION_SERIALIZABLE);
                };
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Isolation experiment " + experiment.slug() + " failed with SQLSTATE " + sqlState(failure),
                        failure);
            }
        }

        /**
         * Opens both connections with try-with-resources, sets their isolation levels and {@code autoCommit(false)},
         * runs the body and in a finally block rolls back, restores auto-commit and the original isolation level before
         * closing. Both connections are held only for the duration of the experiment.
         */
        private Observation execute(int aLevel, int bLevel, UUID runId, ExperimentBody body) throws SQLException {
            try (Connection a = dataSource.getConnection();
                    Connection b = dataSource.getConnection()) {
                int originalA = a.getTransactionIsolation();
                int originalB = b.getTransactionIsolation();
                try {
                    a.setTransactionIsolation(aLevel);
                    a.setAutoCommit(false);
                    b.setTransactionIsolation(bLevel);
                    b.setAutoCommit(false);
                    String aIsolation = isolationName(a.getTransactionIsolation());
                    String bIsolation = isolationName(b.getTransactionIsolation());
                    List<Step> steps = new ArrayList<>();
                    Result result = body.run(a, b, runId, steps);
                    return new Observation(
                            aIsolation,
                            bIsolation,
                            result.firstRead(),
                            result.secondRead(),
                            result.bRead(),
                            result.finalValue(),
                            result.anomalyObserved(),
                            result.sqlState(),
                            List.copyOf(steps));
                } finally {
                    reset(a, originalA);
                    reset(b, originalB);
                }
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

        private Observation dirtyRead(UUID runId) throws SQLException {
            return execute(
                    Connection.TRANSACTION_READ_UNCOMMITTED,
                    Connection.TRANSACTION_READ_COMMITTED,
                    runId,
                    (a, b, id, steps) -> {
                        begin(steps, a, b);
                        updateBalance(b, id, ALICE, UNCOMMITTED_BALANCE);
                        steps.add(step("B", "tx02.step.balanceUpdateUncommitted", "B", UNCOMMITTED_BALANCE));
                        int read = readBalance(a, id, ALICE);
                        steps.add(step("A", "tx02.step.read", "A", read));
                        b.rollback();
                        steps.add(step("B", "tx02.step.rollback", "B"));
                        a.commit();
                        steps.add(step("A", "tx02.step.commit", "A"));
                        return new Result(read, null, null, read, read != INITIAL_BALANCE, NO_SQLSTATE, steps);
                    });
        }

        private Observation nonRepeatableRead(UUID runId, int aLevel) throws SQLException {
            return execute(aLevel, Connection.TRANSACTION_READ_COMMITTED, runId, (a, b, id, steps) -> {
                begin(steps, a, b);
                int first = readBalance(a, id, ALICE);
                steps.add(step("A", "tx02.step.read", "A", first));
                updateBalance(b, id, ALICE, UPDATED_BALANCE);
                steps.add(step("B", "tx02.step.balanceUpdate", "B", UPDATED_BALANCE));
                b.commit();
                steps.add(step("B", "tx02.step.commit", "B"));
                int second = readBalance(a, id, ALICE);
                steps.add(step("A", "tx02.step.read", "A", second));
                a.commit();
                steps.add(step("A", "tx02.step.commit", "A"));
                return new Result(first, second, null, second, second != first, NO_SQLSTATE, steps);
            });
        }

        private Observation phantomRead(UUID runId, int aLevel) throws SQLException {
            return execute(aLevel, Connection.TRANSACTION_READ_COMMITTED, runId, (a, b, id, steps) -> {
                begin(steps, a, b);
                int first = countAbove(a, id, PHANTOM_THRESHOLD);
                steps.add(step("A", "tx02.step.count", "A", first));
                insertRow(b, id, CAROL, INSERTED_BALANCE, false);
                steps.add(step("B", "tx02.step.insert", "B", CAROL, INSERTED_BALANCE));
                b.commit();
                steps.add(step("B", "tx02.step.commit", "B"));
                int second = countAbove(a, id, PHANTOM_THRESHOLD);
                steps.add(step("A", "tx02.step.count", "A", second));
                a.commit();
                steps.add(step("A", "tx02.step.commit", "A"));
                return new Result(first, second, null, second, second != first, NO_SQLSTATE, steps);
            });
        }

        private Observation lostUpdate(UUID runId, int level) throws SQLException {
            return execute(level, level, runId, (a, b, id, steps) -> {
                begin(steps, a, b);
                int aRead = readBalance(a, id, ALICE);
                steps.add(step("A", "tx02.step.read", "A", aRead));
                int bRead = readBalance(b, id, ALICE);
                steps.add(step("B", "tx02.step.read", "B", bRead));
                int aBalance = aRead + A_DEPOSIT;
                updateBalance(a, id, ALICE, aBalance);
                steps.add(step("A", "tx02.step.balanceUpdate", "A", aBalance));
                a.commit();
                steps.add(step("A", "tx02.step.commit", "A"));
                String state = NO_SQLSTATE;
                try {
                    int bBalance = bRead + B_DEPOSIT;
                    updateBalance(b, id, ALICE, bBalance);
                    steps.add(step("B", "tx02.step.balanceUpdate", "B", bBalance));
                } catch (SQLException failure) {
                    state = sqlState(failure);
                    steps.add(step("B", "tx02.step.updateFailed", "B", state));
                }
                if (NO_SQLSTATE.equals(state)) {
                    b.commit();
                    steps.add(step("B", "tx02.step.commit", "B"));
                } else {
                    rollbackQuietly(b);
                    steps.add(step("B", "tx02.step.rollback", "B"));
                }
                int finalBalance = readBalance(b, id, ALICE);
                return new Result(aRead, null, bRead, finalBalance, finalBalance != aBalance, state, steps);
            });
        }

        private Observation writeSkew(UUID runId, int level) throws SQLException {
            return execute(level, level, runId, (a, b, id, steps) -> {
                begin(steps, a, b);
                int aCount = countOnCall(a, id);
                steps.add(step("A", "tx02.step.onCallCount", "A", aCount));
                int bCount = countOnCall(b, id);
                steps.add(step("B", "tx02.step.onCallCount", "B", bCount));
                updateOnCall(a, id, ALICE);
                steps.add(step("A", "tx02.step.offCall", "A", ALICE));
                a.commit();
                steps.add(step("A", "tx02.step.commit", "A"));
                String state = NO_SQLSTATE;
                try {
                    updateOnCall(b, id, BOB);
                    steps.add(step("B", "tx02.step.offCall", "B", BOB));
                } catch (SQLException failure) {
                    state = sqlState(failure);
                    steps.add(step("B", "tx02.step.updateFailed", "B", state));
                }
                if (NO_SQLSTATE.equals(state)) {
                    try {
                        b.commit();
                        steps.add(step("B", "tx02.step.commit", "B"));
                    } catch (SQLException failure) {
                        state = sqlState(failure);
                        steps.add(step("B", "tx02.step.commitFailed", "B", state));
                    }
                }
                if (!NO_SQLSTATE.equals(state)) {
                    rollbackQuietly(b);
                    steps.add(step("B", "tx02.step.rollback", "B"));
                }
                int finalCount = countOnCall(b, id);
                return new Result(aCount, null, bCount, finalCount, finalCount == 0, state, steps);
            });
        }

        private static void begin(List<Step> steps, Connection a, Connection b) throws SQLException {
            steps.add(step("A", "tx02.step.begin", "A", isolationName(a.getTransactionIsolation())));
            steps.add(step("B", "tx02.step.begin", "B", isolationName(b.getTransactionIsolation())));
        }

        private static Step step(String actor, String key, Object... arguments) {
            return new Step(actor, TraceText.get(key, arguments));
        }

        private static int readBalance(Connection connection, UUID runId, String owner) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(SELECT_BALANCE)) {
                statement.setObject(1, runId);
                statement.setString(2, owner);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getInt(1);
                }
            }
        }

        private static void updateBalance(Connection connection, UUID runId, String owner, int balance)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(UPDATE_BALANCE)) {
                statement.setInt(1, balance);
                statement.setObject(2, runId);
                statement.setString(3, owner);
                statement.executeUpdate();
            }
        }

        private static int countAbove(Connection connection, UUID runId, int threshold) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(COUNT_ABOVE)) {
                statement.setObject(1, runId);
                statement.setInt(2, threshold);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getInt(1);
                }
            }
        }

        private static void insertRow(Connection connection, UUID runId, String owner, int balance, boolean onCall)
                throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(INSERT_ROW)) {
                statement.setObject(1, runId);
                statement.setString(2, owner);
                statement.setInt(3, balance);
                statement.setBoolean(4, onCall);
                statement.executeUpdate();
            }
        }

        private static int countOnCall(Connection connection, UUID runId) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(COUNT_ON_CALL)) {
                statement.setObject(1, runId);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getInt(1);
                }
            }
        }

        private static void updateOnCall(Connection connection, UUID runId, String owner) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(UPDATE_ON_CALL)) {
                statement.setObject(1, runId);
                statement.setString(2, owner);
                statement.executeUpdate();
            }
        }

        private static void rollbackQuietly(Connection connection) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // A failed COMMIT already ended the transaction on the server; the finally block resets the connection.
            }
        }
    }
}
