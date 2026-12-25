package com.javadeeplab.database.deadlock.service.impl;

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
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.javadeeplab.database.deadlock.dto.DeadlockLabResult;
import com.javadeeplab.database.deadlock.dto.DeadlockLabResult.Calculation;
import com.javadeeplab.database.deadlock.model.DeadlockExperiment;
import com.javadeeplab.database.deadlock.service.DeadlockLabService;
import com.javadeeplab.trace.context.TraceContext;
import com.javadeeplab.trace.context.TraceContextHolder;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Produces a real PostgreSQL deadlock and inspects lock waits with {@code pg_locks} and {@code pg_blocking_pids}.
 * Every experiment gets a fresh UUID run id, seeds two {@code lab_dl_account} rows ({@code account-1} and
 * {@code account-2}, balance 100 each) with auto-commit JdbcTemplate inserts and deletes its own rows in a finally
 * block. The runner opens three connections from the application {@link DataSource}: A and B with autoCommit false and
 * {@code SET LOCAL statement_timeout = '5s'} plus {@code SET LOCAL lock_timeout = '4s'} as safety nets, and an
 * auto-commit observer that polls {@code pg_locks} every 20 ms until a session really waits (up to 3 s). The blocking
 * UPDATE statements run on a two-thread {@link ExecutorService} that is always shut down in a finally block, and the
 * observer reads each backend pid with {@code SELECT pg_backend_pid()}. {@code deadlock} makes A lock account-1 and B
 * lock account-2 before each asks for the other row, so PostgreSQL detects the cycle after {@code deadlock_timeout}
 * (1 s default) and aborts exactly one side with SQLSTATE 40P01; the victim rolls back and the survivor commits both of
 * its updates (final balance sum 180). {@code consistent-order} makes both lock account-1 then account-2 in the same
 * order: B waits for A, nobody deadlocks and both commit (final balance sum 160). {@code blocking-view} holds
 * account-1 on A while B waits, snapshots the waiting lock and {@code pg_blocking_pids(B)} from the observer, then
 * rolls both back (final balance sum 200). The SQL each step ran is captured from the trace SQL events; worker
 * threads borrow the request trace context only so datasource-proxy records their SQL, while every NOTE event is
 * recorded on the request thread after the runner returned: one OBSERVED note per step with pids, pg_locks rows and
 * blocking pids, a cleanup note and a final checked note with {@code data.calculations}.
 */
@Service
public class DeadlockLabServiceImpl implements DeadlockLabService {

    static final String INSERT_ACCOUNT =
            "INSERT INTO lab_dl_account (run_id, name, balance) VALUES (?, ?, ?) RETURNING id";
    static final String SELECT_BALANCE_SUM = "SELECT COALESCE(SUM(balance), 0) FROM lab_dl_account WHERE run_id = ?";
    static final String DELETE_RUN = "DELETE FROM lab_dl_account WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_dl_account WHERE run_id = ?";
    static final String UPDATE_BALANCE = "UPDATE lab_dl_account SET balance = balance - ? WHERE id = ?";

    static final String SELECT_BACKEND_PID = "SELECT pg_backend_pid()";
    static final String COUNT_WAITING_LOCKS = "SELECT count(*) FROM pg_locks WHERE pid = ? AND NOT granted";
    static final String SELECT_WAITING_LOCKS =
            "SELECT locktype, mode, granted FROM pg_locks WHERE pid = ? AND NOT granted";
    static final String SELECT_BLOCKING_PIDS = "SELECT pg_blocking_pids(?)";
    static final String SET_STATEMENT_TIMEOUT = "SET LOCAL statement_timeout = '5s'";
    static final String SET_LOCK_TIMEOUT = "SET LOCAL lock_timeout = '4s'";

    static final String ACCOUNT_1 = "account-1";
    static final String ACCOUNT_2 = "account-2";
    static final int INITIAL_BALANCE = 100;
    static final int DECREMENT = 10;
    static final String NONE = "none";
    static final String NO_SQLSTATE = NONE;
    static final String NO_VICTIM = NONE;
    static final String DEADLOCK_DETECTED = "40P01";
    static final String VICTIM_A = "A";
    static final String VICTIM_B = "B";
    static final String VICTIM_EXPECTED = "A or B";
    static final String EXPECTED_WAITING_LOCK_TYPE = "transactionid";

    static final long WAIT_POLL_MILLIS = 20;
    static final long WAIT_LIMIT_NANOS = TimeUnit.SECONDS.toNanos(3);
    static final long FUTURE_TIMEOUT_SECONDS = 8;

    private static final String CLASS_NAME = DeadlockLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public DeadlockLabServiceImpl(
            DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder, DeadlockSqlCapture sqlCapture) {
        this(jdbcTemplate, recorder, new JdbcExperimentRunner(dataSource, sqlCapture));
    }

    DeadlockLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public DeadlockLabResult run(DeadlockExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        int finalBalanceSum;
        try {
            long[] ids = seed(runId);
            observation = runner.run(experiment, runId, ids[0], ids[1]);
            finalBalanceSum = readBalanceSum(runId);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("dl01.step.explanation");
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
                        EventType.NOTE, Layer.SERVICE, TraceText.get("dl01.step.cleanup", rowsLeftAfterCleanup))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(stepExplanation)
                .status(TraceStatus.SUCCESS)
                .data(Map.of("deadlockStep", "cleanup", "rowsLeftAfterCleanup", rowsLeftAfterCleanup)));

        List<Calculation> calculations = calculations(experiment, observation, finalBalanceSum, rowsLeftAfterCleanup);
        recordChecked(slug, methodName, "dl01.explain." + slug, calculations);
        return new DeadlockLabResult(slug, calculations);
    }

    private void recordChecked(String slug, String methodName, String explanationKey, List<Calculation> calculations) {
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("dl01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get(explanationKey))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(DeadlockLabServiceImpl::asMap).toList())));
    }

    private static Map<String, Object> noteData(Step step) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("deadlockStep", step.actor());
        data.putAll(step.data());
        return Map.copyOf(data);
    }

    /** Seeds this run id's two accounts with auto-commit inserts and returns the generated ids in account order. */
    private long[] seed(UUID runId) {
        Long first = jdbcTemplate.queryForObject(INSERT_ACCOUNT, Long.class, runId, ACCOUNT_1, INITIAL_BALANCE);
        Long second = jdbcTemplate.queryForObject(INSERT_ACCOUNT, Long.class, runId, ACCOUNT_2, INITIAL_BALANCE);
        if (first == null || second == null) {
            throw new IllegalStateException("Seeding lab_dl_account returned no id");
        }
        return new long[] {first, second};
    }

    private int readBalanceSum(UUID runId) {
        Long sum = jdbcTemplate.queryForObject(SELECT_BALANCE_SUM, Long.class, runId);
        return sum == null ? 0 : sum.intValue();
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(DeadlockExperiment experiment) {
        return switch (experiment) {
            case DEADLOCK -> "deadlock";
            case CONSISTENT_ORDER -> "consistentOrder";
            case BLOCKING_VIEW -> "blockingView";
        };
    }

    static int expectedFinalBalanceSum(DeadlockExperiment experiment) {
        return switch (experiment) {
            case DEADLOCK -> 2 * INITIAL_BALANCE - 2 * DECREMENT;
            case CONSISTENT_ORDER -> 2 * INITIAL_BALANCE - 4 * DECREMENT;
            case BLOCKING_VIEW -> 2 * INITIAL_BALANCE;
        };
    }

    static int expectedDeadlocks(DeadlockExperiment experiment) {
        return experiment == DeadlockExperiment.DEADLOCK ? 1 : 0;
    }

    static int expectedCommitted(DeadlockExperiment experiment) {
        return switch (experiment) {
            case DEADLOCK -> 1;
            case CONSISTENT_ORDER -> 2;
            case BLOCKING_VIEW -> 0;
        };
    }

    static int expectedRolledBack(DeadlockExperiment experiment) {
        return switch (experiment) {
            case DEADLOCK -> 1;
            case CONSISTENT_ORDER -> 0;
            case BLOCKING_VIEW -> 2;
        };
    }

    static boolean victimIsAOrB(String victim) {
        return VICTIM_A.equals(victim) || VICTIM_B.equals(victim);
    }

    /**
     * Builds the checked facts for one experiment from what the runner observed and the balances read from the
     * database afterwards. The expected values are PostgreSQL's documented locking behaviour, hard-coded per
     * experiment; every row is exact only when the observed value matches the expected one. The victim row is
     * informational: PostgreSQL picks either side, so its expected value is {@code A or B} and it is exact when the
     * observed victim is A or B.
     */
    static List<Calculation> calculations(
            DeadlockExperiment experiment, Observation observed, int finalBalanceSum, int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        switch (experiment) {
            case DEADLOCK -> {
                calculations.add(number(
                        "deadlocks detected (40P01)", observed.deadlocksDetected(), expectedDeadlocks(experiment)));
                calculations.add(number("transactions committed", observed.committed(), expectedCommitted(experiment)));
                calculations.add(
                        number("transactions rolled back", observed.rolledBack(), expectedRolledBack(experiment)));
                calculations.add(new Calculation(
                        "victim", "String", observed.victim(), VICTIM_EXPECTED, victimIsAOrB(observed.victim())));
                calculations.add(number("final balance sum", finalBalanceSum, expectedFinalBalanceSum(experiment)));
                calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
            }
            case CONSISTENT_ORDER -> {
                calculations.add(number(
                        "deadlocks detected (40P01)", observed.deadlocksDetected(), expectedDeadlocks(experiment)));
                calculations.add(number("transactions committed", observed.committed(), expectedCommitted(experiment)));
                calculations.add(bool("B waited for A", observed.bWaited(), true));
                calculations.add(number("final balance sum", finalBalanceSum, expectedFinalBalanceSum(experiment)));
                calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
            }
            case BLOCKING_VIEW -> {
                calculations.add(number("B waiting locks (granted = false)", observed.waitingLocks(), 1));
                calculations.add(text("B waiting lock type", observed.waitingLockType(), EXPECTED_WAITING_LOCK_TYPE));
                calculations.add(bool("pg_blocking_pids(B) contains A pid", observed.blockingContainsA(), true));
                calculations.add(number("final balance sum", finalBalanceSum, expectedFinalBalanceSum(experiment)));
                calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
            }
        }
        return List.copyOf(calculations);
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean isLabStatement(String sql) {
        return normalizeSql(sql).contains("lab_dl_account");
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

    /** Runs one experiment against PostgreSQL and returns what it observed before the fresh balance query. */
    interface ExperimentRunner {

        Observation run(DeadlockExperiment experiment, UUID runId, long row1, long row2);
    }

    /** One observed step: the session that acted, its localized title and extra note data. */
    record Step(String actor, String title, Map<String, Object> data) {}

    /**
     * What one experiment observed: deadlocks, committed and rolled back transactions, the deadlock victim (or
     * {@code none}), whether B waited for A, the waiting {@code pg_locks} rows of B, whether
     * {@code pg_blocking_pids(B)} contains the backend pid of A and the recorded steps.
     */
    record Observation(
            int deadlocksDetected,
            int committed,
            int rolledBack,
            String victim,
            boolean bWaited,
            int waitingLocks,
            String waitingLockType,
            String waitingLockMode,
            boolean blockingContainsA,
            List<Step> steps) {}

    /** One not-granted {@code pg_locks} row of a waiting backend. */
    record WaitingLock(String lockType, String mode, boolean granted) {

        Map<String, Object> asMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("locktype", lockType);
            map.put("mode", mode);
            map.put("granted", granted);
            return Map.copyOf(map);
        }
    }

    /** The result of one UPDATE on a connection: rows updated, the SQLSTATE when it failed and the captured SQL. */
    private record UpdateOutcome(int rowsUpdated, String sqlState, String sql) {}

    /** The two updates transaction B runs in consistent-order, each with its own captured SQL. */
    private record TwoUpdates(UpdateOutcome first, UpdateOutcome second) {}

    /** Opens A, B and an auto-commit observer from the application DataSource and runs one experiment. */
    private static final class JdbcExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;
        private final DeadlockSqlCapture sqlCapture;

        private JdbcExperimentRunner(DataSource dataSource, DeadlockSqlCapture sqlCapture) {
            this.dataSource = dataSource;
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(DeadlockExperiment experiment, UUID runId, long row1, long row2) {
            TraceContext traceContext = TraceContextHolder.current().orElse(null);
            try (Connection a = dataSource.getConnection();
                    Connection b = dataSource.getConnection();
                    Connection observer = dataSource.getConnection()) {
                int originalA = a.getTransactionIsolation();
                int originalB = b.getTransactionIsolation();
                boolean originalObserverAutoCommit = observer.getAutoCommit();
                try {
                    a.setAutoCommit(false);
                    b.setAutoCommit(false);
                    observer.setAutoCommit(true);
                    prepareTransaction(a);
                    prepareTransaction(b);
                    int pidA = backendPid(a);
                    int pidB = backendPid(b);
                    return switch (experiment) {
                        case DEADLOCK -> deadlock(a, b, observer, pidA, pidB, row1, row2, traceContext);
                        case CONSISTENT_ORDER -> consistentOrder(a, b, observer, pidA, pidB, row1, row2, traceContext);
                        case BLOCKING_VIEW -> blockingView(a, b, observer, pidA, pidB, row1, traceContext);
                    };
                } finally {
                    reset(a, originalA);
                    reset(b, originalB);
                    resetObserver(observer, originalObserverAutoCommit);
                }
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Deadlock experiment " + experiment.slug() + " failed with SQLSTATE " + sqlState(failure),
                        failure);
            }
        }

        /** Safety nets only: a waiting statement can neither take longer than 5 s nor wait on a lock past 4 s. */
        private static void prepareTransaction(Connection connection) throws SQLException {
            try (Statement statement = connection.createStatement()) {
                statement.execute(SET_STATEMENT_TIMEOUT);
                statement.execute(SET_LOCK_TIMEOUT);
            }
        }

        private static void reset(Connection connection, int originalIsolation) {
            rollbackQuietly(connection);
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

        private static void resetObserver(Connection connection, boolean originalAutoCommit) {
            try {
                connection.setAutoCommit(originalAutoCommit);
            } catch (SQLException ignored) {
                // Best effort; HikariCP resets connection state when the connection returns to the pool.
            }
        }

        /**
         * A locks account-1 and B locks account-2, then A asks for account-2 on worker 1 and B asks for account-1 on
         * worker 2. PostgreSQL detects the cycle after deadlock_timeout and aborts exactly one side with SQLSTATE
         * 40P01; the victim rolls back and the survivor commits both of its updates.
         */
        private Observation deadlock(
                Connection a,
                Connection b,
                Connection observer,
                int pidA,
                int pidB,
                long row1,
                long row2,
                TraceContext traceContext)
                throws SQLException {
            ExecutorService executor = newExecutor();
            UpdateOutcome aFirst;
            UpdateOutcome bFirst;
            List<WaitingLock> aWaiting;
            List<WaitingLock> bWaiting;
            List<Integer> blockersOfB;
            UpdateOutcome aSecond;
            UpdateOutcome bSecond;
            String victim;
            String survivor;
            try {
                aFirst = updateCaptured(a, row1, DECREMENT);
                requireSuccess(aFirst, "A first update");
                bFirst = updateCaptured(b, row2, DECREMENT);
                requireSuccess(bFirst, "B first update");

                Future<UpdateOutcome> aSecondFuture =
                        submit(executor, traceContext, () -> updateCaptured(a, row2, DECREMENT));
                aWaiting = awaitWaiting(observer, pidA, "A");
                Future<UpdateOutcome> bSecondFuture =
                        submit(executor, traceContext, () -> updateCaptured(b, row1, DECREMENT));
                bWaiting = awaitWaiting(observer, pidB, "B");
                blockersOfB = blockingPids(observer, pidB);
                aSecond = join(aSecondFuture, "A second update");
                bSecond = join(bSecondFuture, "B second update");

                int deadlocks = (isDeadlock(aSecond) ? 1 : 0) + (isDeadlock(bSecond) ? 1 : 0);
                if (deadlocks != 1) {
                    rollbackQuietly(a);
                    rollbackQuietly(b);
                    throw new IllegalStateException("Expected exactly one deadlock with SQLSTATE " + DEADLOCK_DETECTED
                            + " but A returned SQLSTATE " + aSecond.sqlState() + " and B returned SQLSTATE "
                            + bSecond.sqlState());
                }
                if (isDeadlock(aSecond)) {
                    requireSuccess(bSecond, "B second update");
                    victim = VICTIM_A;
                    survivor = VICTIM_B;
                    rollbackQuietly(a);
                    b.commit();
                } else {
                    requireSuccess(aSecond, "A second update");
                    victim = VICTIM_B;
                    survivor = VICTIM_A;
                    rollbackQuietly(b);
                    a.commit();
                }
            } catch (SQLException | RuntimeException failure) {
                rollbackQuietly(a);
                throw failure;
            } finally {
                shutdown(executor);
            }

            UpdateOutcome victimOutcome = VICTIM_A.equals(victim) ? aSecond : bSecond;
            List<Step> steps = List.of(
                    lockStep("A", ACCOUNT_1, pidA, aFirst),
                    lockStep("B", ACCOUNT_2, pidB, bFirst),
                    step(
                            "A",
                            TraceText.get("dl01.step.wait", "A", ACCOUNT_2, DECREMENT, pidA),
                            aSecond.sql(),
                            waitData(ACCOUNT_2, pidA, aWaiting, null)),
                    step(
                            "B",
                            TraceText.get("dl01.step.deadlock", "B", ACCOUNT_1, DECREMENT, ACCOUNT_2, pidB),
                            bSecond.sql(),
                            waitData(ACCOUNT_1, pidB, bWaiting, blockersOfB)),
                    step(
                            victim,
                            TraceText.get("dl01.step.victim", victim, survivor),
                            victimOutcome.sql(),
                            victimData(pidA, pidB, victim, survivor)));
            return new Observation(
                    1,
                    1,
                    1,
                    victim,
                    true,
                    bWaiting.size(),
                    firstLockType(bWaiting),
                    firstLockMode(bWaiting),
                    blockersOfB.contains(pidA),
                    steps);
        }

        /**
         * Both transactions lock in id order: A updates account-1 and B blocks on it on a worker thread. Once the
         * observer sees B waiting, A updates account-2 and commits; B then finishes account-1, updates account-2 and
         * commits too. Nobody deadlocks and both decrements are applied to both rows.
         */
        private Observation consistentOrder(
                Connection a,
                Connection b,
                Connection observer,
                int pidA,
                int pidB,
                long row1,
                long row2,
                TraceContext traceContext)
                throws SQLException {
            ExecutorService executor = newExecutor();
            UpdateOutcome aFirst;
            UpdateOutcome aSecond;
            List<WaitingLock> bWaiting;
            List<Integer> blockersOfB;
            TwoUpdates bUpdates;
            try {
                aFirst = updateCaptured(a, row1, DECREMENT);
                requireSuccess(aFirst, "A first update");
                Future<TwoUpdates> bFuture = submit(
                        executor,
                        traceContext,
                        () -> new TwoUpdates(updateCaptured(b, row1, DECREMENT), updateCaptured(b, row2, DECREMENT)));
                bWaiting = awaitWaiting(observer, pidB, "B");
                blockersOfB = blockingPids(observer, pidB);
                aSecond = updateCaptured(a, row2, DECREMENT);
                requireSuccess(aSecond, "A second update");
                a.commit();
                bUpdates = join(bFuture, "B transaction");
                requireSuccess(bUpdates.first(), "B first update");
                requireSuccess(bUpdates.second(), "B second update");
                b.commit();
            } catch (SQLException | RuntimeException failure) {
                rollbackQuietly(a);
                throw failure;
            } finally {
                shutdown(executor);
            }

            List<Step> steps = List.of(
                    lockStep("A", ACCOUNT_1, pidA, aFirst),
                    step(
                            "B",
                            TraceText.get("dl01.step.wait", "B", ACCOUNT_1, DECREMENT, pidB),
                            bUpdates.first().sql(),
                            waitData(ACCOUNT_1, pidB, bWaiting, blockersOfB)),
                    step(
                            "A",
                            TraceText.get("dl01.step.aCommit", ACCOUNT_2, DECREMENT),
                            aSecond.sql(),
                            lockData(ACCOUNT_2, pidA, aSecond)),
                    step(
                            "B",
                            TraceText.get("dl01.step.bCommit", ACCOUNT_2, DECREMENT),
                            bUpdates.second().sql(),
                            lockData(ACCOUNT_2, pidB, bUpdates.second())));
            return new Observation(
                    0,
                    2,
                    0,
                    NO_VICTIM,
                    true,
                    bWaiting.size(),
                    firstLockType(bWaiting),
                    firstLockMode(bWaiting),
                    blockersOfB.contains(pidA),
                    steps);
        }

        /**
         * A updates account-1 and holds the row lock while B blocks on the same row on a worker thread. Once the
         * observer sees B waiting, it snapshots the not-granted {@code pg_locks} rows of B and
         * {@code pg_blocking_pids(B)}. A then rolls back, B finishes its update and B rolls back too, so nothing
         * changes.
         */
        private Observation blockingView(
                Connection a,
                Connection b,
                Connection observer,
                int pidA,
                int pidB,
                long row1,
                TraceContext traceContext)
                throws SQLException {
            ExecutorService executor = newExecutor();
            UpdateOutcome aFirst;
            UpdateOutcome bUpdate;
            List<WaitingLock> bWaiting;
            List<Integer> blockersOfB;
            try {
                aFirst = updateCaptured(a, row1, DECREMENT);
                requireSuccess(aFirst, "A first update");
                Future<UpdateOutcome> bFuture =
                        submit(executor, traceContext, () -> updateCaptured(b, row1, DECREMENT));
                try {
                    bWaiting = awaitWaiting(observer, pidB, "B");
                    blockersOfB = blockingPids(observer, pidB);
                    rollbackQuietly(a);
                    bUpdate = join(bFuture, "B update");
                    requireSuccess(bUpdate, "B update");
                    rollbackQuietly(b);
                } catch (SQLException | RuntimeException failure) {
                    rollbackQuietly(a);
                    throw failure;
                }
            } finally {
                shutdown(executor);
            }

            WaitingLock first = bWaiting.getFirst();
            List<Step> steps = List.of(
                    lockStep("A", ACCOUNT_1, pidA, aFirst),
                    step(
                            "B",
                            TraceText.get("dl01.step.wait", "B", ACCOUNT_1, DECREMENT, pidB),
                            bUpdate.sql(),
                            waitData(ACCOUNT_1, pidB, bWaiting, blockersOfB)),
                    step(
                            "observer",
                            TraceText.get("dl01.step.observer", pidB, first.lockType(), first.mode(), pidA),
                            null,
                            observerData(pidA, pidB, bWaiting, blockersOfB)),
                    step("A", TraceText.get("dl01.step.rollback", ACCOUNT_1), null, rollbackData(pidA, pidB)));
            return new Observation(
                    0,
                    0,
                    2,
                    NO_VICTIM,
                    true,
                    bWaiting.size(),
                    first.lockType(),
                    first.mode(),
                    blockersOfB.contains(pidA),
                    steps);
        }

        private Step lockStep(String actor, String account, int pid, UpdateOutcome outcome) {
            return step(
                    actor,
                    TraceText.get("dl01.step.lock", actor, account, DECREMENT, pid),
                    outcome.sql(),
                    lockData(account, pid, outcome));
        }

        private static Map<String, Object> lockData(String account, int pid, UpdateOutcome outcome) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pid", pid);
            data.put("account", account);
            data.put("delta", DECREMENT);
            data.put("rowsUpdated", outcome.rowsUpdated());
            return data;
        }

        private static Map<String, Object> waitData(
                String account, int pid, List<WaitingLock> waitingLocks, List<Integer> blockingPids) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pid", pid);
            data.put("account", account);
            data.put("waited", true);
            data.put("waitingLocks", waitingLockRows(waitingLocks));
            if (blockingPids != null) {
                data.put("blockingPids", blockingPids);
            }
            return data;
        }

        private static Map<String, Object> victimData(int pidA, int pidB, String victim, String survivor) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pidA", pidA);
            data.put("pidB", pidB);
            data.put("victim", victim);
            data.put("survivor", survivor);
            data.put("sqlState", DEADLOCK_DETECTED);
            data.put("deadlocksDetected", 1);
            data.put("committed", 1);
            data.put("rolledBack", 1);
            return data;
        }

        private static Map<String, Object> observerData(
                int pidA, int pidB, List<WaitingLock> waitingLocks, List<Integer> blockingPids) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pidA", pidA);
            data.put("pidB", pidB);
            data.put("waitingLocks", waitingLockRows(waitingLocks));
            data.put("blockingPids", blockingPids);
            return data;
        }

        private static Map<String, Object> rollbackData(int pidA, int pidB) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pidA", pidA);
            data.put("pidB", pidB);
            data.put("outcome", "rolled back");
            return data;
        }

        private static List<Map<String, Object>> waitingLockRows(List<WaitingLock> waitingLocks) {
            return waitingLocks.stream().map(WaitingLock::asMap).toList();
        }

        private static String firstLockType(List<WaitingLock> waitingLocks) {
            return waitingLocks.isEmpty() ? NONE : waitingLocks.getFirst().lockType();
        }

        private static String firstLockMode(List<WaitingLock> waitingLocks) {
            return waitingLocks.isEmpty() ? NONE : waitingLocks.getFirst().mode();
        }

        private static Step step(String actor, String title, String sql, Map<String, Object> extra) {
            Map<String, Object> data = new LinkedHashMap<>();
            if (sql != null) {
                data.put("sql", sql);
            }
            data.putAll(extra);
            return new Step(actor, title, Map.copyOf(data));
        }

        private static boolean isDeadlock(UpdateOutcome outcome) {
            return DEADLOCK_DETECTED.equals(outcome.sqlState());
        }

        private static void requireSuccess(UpdateOutcome outcome, String what) {
            if (!NO_SQLSTATE.equals(outcome.sqlState()) || outcome.rowsUpdated() != 1) {
                throw new IllegalStateException(what + " failed with SQLSTATE " + outcome.sqlState() + " and updated "
                        + outcome.rowsUpdated() + " rows");
            }
        }

        private UpdateOutcome updateCaptured(Connection connection, long id, int decrement) {
            DeadlockSqlCapture.Meter meter = sqlCapture.start();
            try {
                int rows = updateBalance(connection, id, decrement);
                return new UpdateOutcome(rows, NO_SQLSTATE, captureSql(meter));
            } catch (SQLException failure) {
                return new UpdateOutcome(0, sqlState(failure), captureSql(meter));
            }
        }

        private String captureSql(DeadlockSqlCapture.Meter meter) {
            List<String> statements = meter.statements().stream()
                    .filter(DeadlockLabServiceImpl::isLabStatement)
                    .toList();
            return statements.isEmpty() ? null : String.join("\n", statements);
        }

        private static ExecutorService newExecutor() {
            return Executors.newFixedThreadPool(2, runnable -> {
                Thread thread = new Thread(runnable, "deadlock-lab-worker");
                thread.setDaemon(true);
                return thread;
            });
        }

        /**
         * Runs the blocking JDBC work on a worker thread. The request trace context is set on the worker only so that
         * datasource-proxy records the SQL events under the same trace; it is always cleared afterwards, and the
         * worker threads are shut down in the caller's finally block.
         */
        private static <T> Future<T> submit(ExecutorService executor, TraceContext traceContext, Callable<T> task) {
            return executor.submit(() -> {
                if (traceContext != null) {
                    TraceContextHolder.set(traceContext);
                }
                try {
                    return task.call();
                } finally {
                    TraceContextHolder.clear();
                }
            });
        }

        private static <T> T join(Future<T> future, String what) {
            try {
                return future.get(FUTURE_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            } catch (TimeoutException timeout) {
                future.cancel(true);
                throw new IllegalStateException(
                        what + " did not finish within " + FUTURE_TIMEOUT_SECONDS + " s", timeout);
            } catch (ExecutionException failure) {
                Throwable cause = failure.getCause();
                if (cause instanceof RuntimeException runtime) {
                    throw runtime;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw new IllegalStateException(what + " failed", cause);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(what + " was interrupted", interrupted);
            }
        }

        private static void shutdown(ExecutorService executor) {
            executor.shutdownNow();
            try {
                executor.awaitTermination(2, TimeUnit.SECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }

        /**
         * Polls {@code pg_locks} from the observer connection every 20 ms for up to 3 s until the backend has a
         * not-granted lock, then returns that backend's not-granted lock rows.
         */
        private static List<WaitingLock> awaitWaiting(Connection observer, int pid, String actor) throws SQLException {
            long deadline = System.nanoTime() + WAIT_LIMIT_NANOS;
            while (System.nanoTime() < deadline) {
                if (countWaitingLocks(observer, pid) > 0) {
                    List<WaitingLock> locks = waitingLocks(observer, pid);
                    if (!locks.isEmpty()) {
                        return locks;
                    }
                }
                try {
                    Thread.sleep(WAIT_POLL_MILLIS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException("Polling pg_locks for " + actor + " was interrupted", interrupted);
                }
            }
            throw new IllegalStateException(actor + " never waited on a lock within 3 s of polling pg_locks");
        }

        private static long countWaitingLocks(Connection observer, int pid) throws SQLException {
            try (PreparedStatement statement = observer.prepareStatement(COUNT_WAITING_LOCKS)) {
                statement.setInt(1, pid);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    return resultSet.getLong(1);
                }
            }
        }

        private static List<WaitingLock> waitingLocks(Connection observer, int pid) throws SQLException {
            try (PreparedStatement statement = observer.prepareStatement(SELECT_WAITING_LOCKS)) {
                statement.setInt(1, pid);
                try (ResultSet resultSet = statement.executeQuery()) {
                    List<WaitingLock> locks = new ArrayList<>();
                    while (resultSet.next()) {
                        locks.add(new WaitingLock(
                                resultSet.getString(1), resultSet.getString(2), resultSet.getBoolean(3)));
                    }
                    return List.copyOf(locks);
                }
            }
        }

        private static List<Integer> blockingPids(Connection observer, int pid) throws SQLException {
            try (PreparedStatement statement = observer.prepareStatement(SELECT_BLOCKING_PIDS)) {
                statement.setInt(1, pid);
                try (ResultSet resultSet = statement.executeQuery()) {
                    resultSet.next();
                    java.sql.Array array = resultSet.getArray(1);
                    if (array == null) {
                        return List.of();
                    }
                    Object value = array.getArray();
                    List<Integer> pids = new ArrayList<>();
                    if (value instanceof Object[] objects) {
                        for (Object entry : objects) {
                            if (entry instanceof Number number) {
                                pids.add(number.intValue());
                            }
                        }
                    } else if (value instanceof int[] ints) {
                        for (int blocking : ints) {
                            pids.add(blocking);
                        }
                    }
                    return List.copyOf(pids);
                }
            }
        }

        private static int backendPid(Connection connection) throws SQLException {
            try (Statement statement = connection.createStatement();
                    ResultSet resultSet = statement.executeQuery(SELECT_BACKEND_PID)) {
                resultSet.next();
                return resultSet.getInt(1);
            }
        }

        private static int updateBalance(Connection connection, long id, int decrement) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(UPDATE_BALANCE)) {
                statement.setInt(1, decrement);
                statement.setLong(2, id);
                return statement.executeUpdate();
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
