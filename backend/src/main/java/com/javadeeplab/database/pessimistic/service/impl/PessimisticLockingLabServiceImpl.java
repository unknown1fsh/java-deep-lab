package com.javadeeplab.database.pessimistic.service.impl;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;

import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult;
import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult.Calculation;
import com.javadeeplab.database.pessimistic.entity.LabLockJob;
import com.javadeeplab.database.pessimistic.model.PessimisticLockingExperiment;
import com.javadeeplab.database.pessimistic.service.PessimisticLockingLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.LockModeType;

/**
 * Runs one pessimistic locking experiment against PostgreSQL with a raw JDBC lock holder A and a JPA contender B on
 * one thread. Every experiment gets a fresh UUID run id and seeds five {@code lab_lk_job} rows ({@code job-1} to
 * {@code job-5}, status {@code NEW}) with auto-commit statements. Holder A is a raw JDBC connection from the
 * application {@link DataSource} with {@code autoCommit(false)}; it takes row locks with plain SQL
 * {@code SELECT id FROM lab_lk_job WHERE id = ? FOR UPDATE} or {@code FOR SHARE} and keeps the transaction open while B
 * tries. Contender B uses JPA inside {@link TransactionTemplate}s on the application JPA transaction manager:
 * {@code EntityManager.find} with {@code LockModeType.PESSIMISTIC_WRITE} or {@code PESSIMISTIC_READ}, or a JPQL query
 * with {@code PESSIMISTIC_WRITE}, plus the {@code jakarta.persistence.lock.timeout} hint. Hibernate 7.4 reads that
 * hint through {@code LockOptionsHelper} into {@code LockOptions.setTimeOut(int)} and the PostgreSQL dialect renders
 * {@code PESSIMISTIC_WRITE} as {@code for no key update of <alias>} (an exclusive row lock that still conflicts with A's
 * plain {@code FOR UPDATE} and {@code FOR SHARE}) and {@code PESSIMISTIC_READ} as {@code for share of <alias>}; the
 * timeout {@code 0} (NOWAIT) appends {@code nowait} and {@code -2} (SKIP LOCKED) appends {@code skip locked}. The
 * lock-timeout experiment instead runs {@code SET LOCAL lock_timeout = '200ms'} on B's transaction connection and
 * uses the plain lock clause without a timeout, so PostgreSQL waits about 200 ms and fails with SQLSTATE 55P03. The
 * SQL Hibernate generated for B is captured from the trace SQL events. Only the lock-timeout experiment waits, and
 * only for the bounded 200 ms timeout. In a finally block A is rolled back, restored to auto-commit and closed
 * (try-with-resources), and the run id rows are deleted. One OBSERVED note is recorded per step, plus a cleanup note
 * and a final checked note with {@code data.calculations}; the expected values are hard-coded per experiment.
 */
@Service
public class PessimisticLockingLabServiceImpl implements PessimisticLockingLabService {

    static final String INSERT_RETURNING_ID =
            "INSERT INTO lab_lk_job (run_id, name, status) VALUES (?, ?, ?) RETURNING id";
    static final String DELETE_RUN = "DELETE FROM lab_lk_job WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_lk_job WHERE run_id = ?";
    static final String SELECT_FOR_UPDATE = "SELECT id FROM lab_lk_job WHERE id = ? FOR UPDATE";
    static final String SELECT_FOR_SHARE = "SELECT id FROM lab_lk_job WHERE id = ? FOR SHARE";
    static final String SET_LOCK_TIMEOUT = "SET LOCAL lock_timeout = '200ms'";
    static final String LOCK_TIMEOUT_HINT = "jakarta.persistence.lock.timeout";

    static final List<String> JOB_NAMES = List.of("job-1", "job-2", "job-3", "job-4", "job-5");
    static final String STATUS_NEW = "NEW";
    static final int NO_WAIT = 0;
    static final int SKIP_LOCKED = -2;
    static final int SKIP_LOCKED_LIMIT = 3;
    static final long WAITED_THRESHOLD_NANOS = TimeUnit.MILLISECONDS.toNanos(150);

    static final String LOCK_MODE_WRITE = "PESSIMISTIC_WRITE";
    static final String LOCK_MODE_READ = "PESSIMISTIC_READ";
    static final String LOCK_EXCEPTION = "PessimisticLockException";
    static final String NO_EXCEPTION = "none";
    static final String NO_SQLSTATE = "none";
    static final String LOCK_NOT_AVAILABLE = "55P03";
    static final String NO_JOBS = "none";

    private static final String CLASS_NAME = PessimisticLockingLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public PessimisticLockingLabServiceImpl(
            DataSource dataSource,
            EntityManagerFactory entityManagerFactory,
            PlatformTransactionManager transactionManager,
            JdbcTemplate jdbcTemplate,
            TraceRecorder recorder,
            PessimisticSqlCapture sqlCapture) {
        this(
                jdbcTemplate,
                recorder,
                new JdbcJpaExperimentRunner(dataSource, entityManagerFactory, transactionManager, sqlCapture));
    }

    PessimisticLockingLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public PessimisticLockingLabResult run(PessimisticLockingExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        try {
            Seed seed = seed(runId);
            observation = runner.run(experiment, runId, seed);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        String stepExplanation = TraceText.get("lk02.step.explanation");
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
                        EventType.NOTE, Layer.SERVICE, TraceText.get("lk02.step.cleanup", rowsLeftAfterCleanup))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(stepExplanation)
                .status(TraceStatus.SUCCESS)
                .data(Map.of("pessimisticStep", "cleanup", "rowsLeftAfterCleanup", rowsLeftAfterCleanup)));

        List<Calculation> calculations = calculations(experiment, observation, rowsLeftAfterCleanup);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("lk02.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("lk02.explain." + slug))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(PessimisticLockingLabServiceImpl::asMap)
                                .toList())));
        return new PessimisticLockingLabResult(slug, calculations);
    }

    private static Map<String, Object> noteData(Step step) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("pessimisticStep", step.actor());
        data.putAll(step.data());
        return Map.copyOf(data);
    }

    /** Seeds this run id's five jobs with separate auto-commit statements and returns their generated ids. */
    private Seed seed(UUID runId) {
        long[] ids = new long[JOB_NAMES.size()];
        for (int i = 0; i < JOB_NAMES.size(); i++) {
            String name = JOB_NAMES.get(i);
            Long id = jdbcTemplate.queryForObject(INSERT_RETURNING_ID, Long.class, runId, name, STATUS_NEW);
            if (id == null) {
                throw new IllegalStateException("Seeding lab_lk_job returned no id for " + name);
            }
            ids[i] = id;
        }
        return new Seed(ids[0], ids[1], ids[2], ids[3], ids[4]);
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(PessimisticLockingExperiment experiment) {
        return switch (experiment) {
            case LOCK_TIMEOUT -> "lockTimeout";
            case NOWAIT -> "nowait";
            case SKIP_LOCKED -> "skipLocked";
            case SHARED_READ -> "sharedRead";
            case AFTER_COMMIT -> "afterCommit";
        };
    }

    static String expectedBLockModes(PessimisticLockingExperiment experiment) {
        return experiment == PessimisticLockingExperiment.SHARED_READ
                ? LOCK_MODE_READ + "," + LOCK_MODE_WRITE
                : LOCK_MODE_WRITE;
    }

    static boolean expectedContainsNowait(PessimisticLockingExperiment experiment) {
        return switch (experiment) {
            case LOCK_TIMEOUT, SKIP_LOCKED -> false;
            case NOWAIT, SHARED_READ, AFTER_COMMIT -> true;
        };
    }

    static boolean expectedContainsSkipLocked(PessimisticLockingExperiment experiment) {
        return experiment == PessimisticLockingExperiment.SKIP_LOCKED;
    }

    static String expectedBException(PessimisticLockingExperiment experiment) {
        return switch (experiment) {
            case LOCK_TIMEOUT, NOWAIT, SHARED_READ -> LOCK_EXCEPTION;
            case SKIP_LOCKED, AFTER_COMMIT -> NO_EXCEPTION;
        };
    }

    static String expectedSqlState(PessimisticLockingExperiment experiment) {
        return switch (experiment) {
            case LOCK_TIMEOUT, NOWAIT, SHARED_READ -> LOCK_NOT_AVAILABLE;
            case SKIP_LOCKED, AFTER_COMMIT -> NO_SQLSTATE;
        };
    }

    static String expectedJobsBGot(PessimisticLockingExperiment experiment) {
        return switch (experiment) {
            case LOCK_TIMEOUT, NOWAIT -> NO_JOBS;
            case SKIP_LOCKED -> "job-3,job-4,job-5";
            case SHARED_READ, AFTER_COMMIT -> "job-1";
        };
    }

    static boolean expectedWaitedAtLeast150Ms(PessimisticLockingExperiment experiment) {
        return experiment == PessimisticLockingExperiment.LOCK_TIMEOUT;
    }

    /**
     * Builds the checked facts for one experiment. The expected values are PostgreSQL's documented row lock behaviour
     * and Hibernate's generated lock clauses, hard-coded here; every row is exact only when the observed value equals
     * the expected one.
     */
    static List<Calculation> calculations(
            PessimisticLockingExperiment experiment, Observation observed, int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(text("B lock mode", String.join(",", observed.bLockModes()), expectedBLockModes(experiment)));
        calculations.add(
                bool("B SQL contains nowait", containsNowait(observed.bSql()), expectedContainsNowait(experiment)));
        calculations.add(bool(
                "B SQL contains skip locked",
                containsSkipLocked(observed.bSql()),
                expectedContainsSkipLocked(experiment)));
        calculations.add(text("B exception", observed.bException(), expectedBException(experiment)));
        calculations.add(text("SQLSTATE", observed.sqlState(), expectedSqlState(experiment)));
        if (experiment == PessimisticLockingExperiment.LOCK_TIMEOUT) {
            calculations.add(
                    bool("B waited >= 150 ms", observed.bWaitedAtLeast150Ms(), expectedWaitedAtLeast150Ms(experiment)));
        }
        calculations.add(text("jobs B got", jobsList(observed.jobsBGot()), expectedJobsBGot(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean containsNowait(List<String> statements) {
        return statements != null
                && statements.stream().anyMatch(sql -> normalizeSql(sql).contains("nowait"));
    }

    static boolean containsSkipLocked(List<String> statements) {
        return statements != null
                && statements.stream().anyMatch(sql -> normalizeSql(sql).contains("skip locked"));
    }

    static String jobsList(List<String> jobs) {
        return jobs == null || jobs.isEmpty() ? NO_JOBS : String.join(",", jobs);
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

    /** The generated ids of this run's five seeded jobs, in {@code job-1} to {@code job-5} order. */
    record Seed(long job1, long job2, long job3, long job4, long job5) {}

    /** Runs one experiment against PostgreSQL and returns what it observed before the rows are deleted. */
    interface ExperimentRunner {

        Observation run(PessimisticLockingExperiment experiment, UUID runId, Seed seed);
    }

    /** One observed step: the side that acted, its localized title shown in the trace and extra note data. */
    record Step(String actor, String title, Map<String, Object> data) {}

    /**
     * What one experiment observed: the lock modes B used in order, the SQL Hibernate generated for B, B's failure (or
     * {@code none}), its SQLSTATE (or {@code none}), the job names B got, whether the lock-timeout wait reached 150 ms
     * and the recorded steps.
     */
    record Observation(
            List<String> bLockModes,
            List<String> bSql,
            String bException,
            String sqlState,
            List<String> jobsBGot,
            boolean bWaitedAtLeast150Ms,
            List<Step> steps) {}

    /** Opens A from the application DataSource and runs B on the application JPA transaction manager, one thread. */
    private static final class JdbcJpaExperimentRunner implements ExperimentRunner {

        private final DataSource dataSource;
        private final EntityManagerFactory entityManagerFactory;
        private final TransactionTemplate transactionTemplate;
        private final PessimisticSqlCapture sqlCapture;

        private JdbcJpaExperimentRunner(
                DataSource dataSource,
                EntityManagerFactory entityManagerFactory,
                PlatformTransactionManager transactionManager,
                PessimisticSqlCapture sqlCapture) {
            this.dataSource = dataSource;
            this.entityManagerFactory = entityManagerFactory;
            this.transactionTemplate = new TransactionTemplate(transactionManager);
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(PessimisticLockingExperiment experiment, UUID runId, Seed seed) {
            try (Connection a = dataSource.getConnection()) {
                boolean originalAutoCommit = a.getAutoCommit();
                try {
                    a.setAutoCommit(false);
                    return switch (experiment) {
                        case LOCK_TIMEOUT -> lockTimeout(a, seed);
                        case NOWAIT -> nowait(a, seed);
                        case SKIP_LOCKED -> skipLocked(a, runId, seed);
                        case SHARED_READ -> sharedRead(a, seed);
                        case AFTER_COMMIT -> afterCommit(a, seed);
                    };
                } finally {
                    reset(a, originalAutoCommit);
                }
            } catch (SQLException failure) {
                throw new IllegalStateException(
                        "Pessimistic locking experiment " + experiment.slug() + " failed with SQLSTATE "
                                + sqlState(failure),
                        failure);
            }
        }

        private static void reset(Connection connection, boolean originalAutoCommit) {
            try {
                connection.rollback();
            } catch (SQLException ignored) {
                // A failed COMMIT may already have ended the transaction; the connection is closed next.
            }
            try {
                connection.setAutoCommit(originalAutoCommit);
            } catch (SQLException ignored) {
                // Best effort; HikariCP resets connection state when the connection returns to the pool.
            }
        }

        private Observation lockTimeout(Connection a, Seed seed) throws SQLException {
            List<Step> steps = new ArrayList<>();
            lockJob(a, SELECT_FOR_UPDATE, seed.job1());
            steps.add(lockStep("job-1", "FOR UPDATE", SELECT_FOR_UPDATE));

            PessimisticSqlCapture.Meter meter = sqlCapture.start();
            long started = System.nanoTime();
            String bException = NO_EXCEPTION;
            String state = NO_SQLSTATE;
            String job = null;
            boolean waitedAtLeast150Ms = false;
            try {
                job = findLocked(seed.job1(), LockModeType.PESSIMISTIC_WRITE, null, true);
            } catch (RuntimeException failure) {
                waitedAtLeast150Ms = System.nanoTime() - started >= WAITED_THRESHOLD_NANOS;
                bException = failure.getClass().getSimpleName();
                state = sqlState(failure);
            }
            List<String> bSql = bSql(meter.statements());
            List<String> jobs = job == null ? List.of() : List.of(job);
            if (NO_EXCEPTION.equals(bException)) {
                steps.add(bLockedStep("job-1", LOCK_MODE_WRITE, jobs, bSql));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bTimeoutFailed", "B", LOCK_MODE_WRITE, "job-1", bException, state),
                        failedData(bSql, bException, state, Map.of("waitedAtLeast150Ms", waitedAtLeast150Ms))));
            }
            return new Observation(
                    List.of(LOCK_MODE_WRITE), bSql, bException, state, jobs, waitedAtLeast150Ms, List.copyOf(steps));
        }

        private Observation nowait(Connection a, Seed seed) throws SQLException {
            List<Step> steps = new ArrayList<>();
            lockJob(a, SELECT_FOR_UPDATE, seed.job1());
            steps.add(lockStep("job-1", "FOR UPDATE", SELECT_FOR_UPDATE));

            PessimisticSqlCapture.Meter meter = sqlCapture.start();
            String bException = NO_EXCEPTION;
            String state = NO_SQLSTATE;
            String job = null;
            try {
                job = findLocked(seed.job1(), LockModeType.PESSIMISTIC_WRITE, NO_WAIT, false);
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                state = sqlState(failure);
            }
            List<String> bSql = bSql(meter.statements());
            List<String> jobs = job == null ? List.of() : List.of(job);
            if (NO_EXCEPTION.equals(bException)) {
                steps.add(bLockedStep("job-1", LOCK_MODE_WRITE, jobs, bSql));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bFailed", "B", LOCK_MODE_WRITE, "job-1", bException, state),
                        failedData(bSql, bException, state, Map.of())));
            }
            return new Observation(List.of(LOCK_MODE_WRITE), bSql, bException, state, jobs, false, List.copyOf(steps));
        }

        private Observation skipLocked(Connection a, UUID runId, Seed seed) throws SQLException {
            List<Step> steps = new ArrayList<>();
            lockJob(a, SELECT_FOR_UPDATE, seed.job1());
            lockJob(a, SELECT_FOR_UPDATE, seed.job2());
            steps.add(lockStep("job-1 and job-2", "FOR UPDATE", SELECT_FOR_UPDATE));

            PessimisticSqlCapture.Meter meter = sqlCapture.start();
            String bException = NO_EXCEPTION;
            String state = NO_SQLSTATE;
            List<String> jobs = List.of();
            try {
                jobs = queryLocked(runId);
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                state = sqlState(failure);
            }
            List<String> bSql = bSql(meter.statements());
            if (NO_EXCEPTION.equals(bException)) {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bSkipLocked", "B", LOCK_MODE_WRITE, jobsList(jobs)),
                        stepData(bSql, Map.of("jobs", jobsList(jobs)))));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bSkipLockedFailed", "B", LOCK_MODE_WRITE, bException, state),
                        failedData(bSql, bException, state, Map.of())));
            }
            return new Observation(List.of(LOCK_MODE_WRITE), bSql, bException, state, jobs, false, List.copyOf(steps));
        }

        private Observation sharedRead(Connection a, Seed seed) throws SQLException {
            List<Step> steps = new ArrayList<>();
            lockJob(a, SELECT_FOR_SHARE, seed.job1());
            steps.add(lockStep("job-1", "FOR SHARE", SELECT_FOR_SHARE));

            String bException = NO_EXCEPTION;
            String state = NO_SQLSTATE;
            LinkedHashSet<String> jobs = new LinkedHashSet<>();

            PessimisticSqlCapture.Meter readMeter = sqlCapture.start();
            String readJob = null;
            String readException = NO_EXCEPTION;
            String readState = NO_SQLSTATE;
            try {
                readJob = findLocked(seed.job1(), LockModeType.PESSIMISTIC_READ, NO_WAIT, false);
                if (readJob != null) {
                    jobs.add(readJob);
                }
            } catch (RuntimeException failure) {
                readException = failure.getClass().getSimpleName();
                readState = sqlState(failure);
                bException = readException;
                state = readState;
            }
            List<String> readSql = bSql(readMeter.statements());
            if (NO_EXCEPTION.equals(readException)) {
                steps.add(
                        bLockedStep("job-1", LOCK_MODE_READ, readJob == null ? List.of() : List.of(readJob), readSql));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bFailed", "B", LOCK_MODE_READ, "job-1", readException, readState),
                        failedData(readSql, readException, readState, Map.of())));
            }

            PessimisticSqlCapture.Meter writeMeter = sqlCapture.start();
            String writeJob = null;
            String writeException = NO_EXCEPTION;
            String writeState = NO_SQLSTATE;
            try {
                writeJob = findLocked(seed.job1(), LockModeType.PESSIMISTIC_WRITE, NO_WAIT, false);
                if (writeJob != null) {
                    jobs.add(writeJob);
                }
            } catch (RuntimeException failure) {
                writeException = failure.getClass().getSimpleName();
                writeState = sqlState(failure);
                if (NO_EXCEPTION.equals(bException)) {
                    bException = writeException;
                    state = writeState;
                }
            }
            List<String> writeSql = bSql(writeMeter.statements());
            if (NO_EXCEPTION.equals(writeException)) {
                steps.add(bLockedStep(
                        "job-1", LOCK_MODE_WRITE, writeJob == null ? List.of() : List.of(writeJob), writeSql));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bFailed", "B", LOCK_MODE_WRITE, "job-1", writeException, writeState),
                        failedData(writeSql, writeException, writeState, Map.of())));
            }

            List<String> bSql = new ArrayList<>(readSql);
            bSql.addAll(writeSql);
            return new Observation(
                    List.of(LOCK_MODE_READ, LOCK_MODE_WRITE),
                    List.copyOf(bSql),
                    bException,
                    state,
                    List.copyOf(jobs),
                    false,
                    List.copyOf(steps));
        }

        private Observation afterCommit(Connection a, Seed seed) throws SQLException {
            List<Step> steps = new ArrayList<>();
            lockJob(a, SELECT_FOR_UPDATE, seed.job1());
            steps.add(lockStep("job-1", "FOR UPDATE", SELECT_FOR_UPDATE));
            a.commit();
            steps.add(new Step("A", TraceText.get("lk02.step.commit", "A"), Map.of()));

            PessimisticSqlCapture.Meter meter = sqlCapture.start();
            String bException = NO_EXCEPTION;
            String state = NO_SQLSTATE;
            String job = null;
            try {
                job = findLocked(seed.job1(), LockModeType.PESSIMISTIC_WRITE, NO_WAIT, false);
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                state = sqlState(failure);
            }
            List<String> bSql = bSql(meter.statements());
            List<String> jobs = job == null ? List.of() : List.of(job);
            if (NO_EXCEPTION.equals(bException)) {
                steps.add(bLockedStep("job-1", LOCK_MODE_WRITE, jobs, bSql));
            } else {
                steps.add(new Step(
                        "B",
                        TraceText.get("lk02.step.bFailed", "B", LOCK_MODE_WRITE, "job-1", bException, state),
                        failedData(bSql, bException, state, Map.of())));
            }
            return new Observation(List.of(LOCK_MODE_WRITE), bSql, bException, state, jobs, false, List.copyOf(steps));
        }

        private static void lockJob(Connection connection, String lockSql, long id) throws SQLException {
            try (PreparedStatement statement = connection.prepareStatement(lockSql)) {
                statement.setLong(1, id);
                try (ResultSet resultSet = statement.executeQuery()) {
                    if (!resultSet.next()) {
                        throw new IllegalStateException("Locked job row " + id + " was not found");
                    }
                }
            }
        }

        /**
         * Runs B's lock attempt in its own JPA transaction. When {@code sessionLockTimeout} is true, the transaction
         * connection first runs {@code SET LOCAL lock_timeout = '200ms'} and the auto-commit mode is checked so the
         * local setting really applies and B cannot wait forever. The hint {@code jakarta.persistence.lock.timeout}
         * is passed only when {@code lockTimeout} is not null: 0 maps to NOWAIT and -2 to SKIP LOCKED in Hibernate's
         * PostgreSQL dialect.
         */
        private String findLocked(long id, LockModeType lockMode, Integer lockTimeout, boolean sessionLockTimeout) {
            return transactionTemplate.execute(status -> {
                EntityManager entityManager = transactionalEntityManager();
                if (sessionLockTimeout) {
                    applyLockTimeout(entityManager.unwrap(Session.class));
                }
                LabLockJob job = lockTimeout == null
                        ? entityManager.find(LabLockJob.class, id, lockMode)
                        : entityManager.find(LabLockJob.class, id, lockMode, Map.of(LOCK_TIMEOUT_HINT, lockTimeout));
                return job == null ? null : job.getName();
            });
        }

        private static void applyLockTimeout(Session session) {
            Boolean autoCommit = session.doReturningWork(connection -> {
                if (connection.getAutoCommit()) {
                    return Boolean.TRUE;
                }
                try (Statement statement = connection.createStatement()) {
                    statement.execute(SET_LOCK_TIMEOUT);
                }
                return Boolean.FALSE;
            });
            if (Boolean.TRUE.equals(autoCommit)) {
                throw new IllegalStateException(
                        "B's JPA transaction connection is in auto-commit mode; SET LOCAL lock_timeout would not apply");
            }
        }

        private List<String> queryLocked(UUID runId) {
            return transactionTemplate.execute(status -> {
                EntityManager entityManager = transactionalEntityManager();
                List<LabLockJob> jobs = entityManager
                        .createQuery(
                                "select j from LabLockJob j where j.runId = :runId order by j.id", LabLockJob.class)
                        .setParameter("runId", runId)
                        .setLockMode(LockModeType.PESSIMISTIC_WRITE)
                        .setHint(LOCK_TIMEOUT_HINT, SKIP_LOCKED)
                        .setMaxResults(SKIP_LOCKED_LIMIT)
                        .getResultList();
                return jobs.stream().map(LabLockJob::getName).toList();
            });
        }

        private EntityManager transactionalEntityManager() {
            EntityManager entityManager = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
            if (entityManager == null) {
                throw new IllegalStateException("No transactional EntityManager is bound to this thread");
            }
            return entityManager;
        }

        private static List<String> bSql(List<String> statements) {
            return statements.stream()
                    .filter(sql -> sql != null && normalizeSql(sql).contains("lab_lk_job"))
                    .toList();
        }

        private static Step lockStep(String jobDescription, String lockClause, String sql) {
            return new Step("A", TraceText.get("lk02.step.lock", "A", jobDescription, lockClause), Map.of("sql", sql));
        }

        private static Step bLockedStep(String jobName, String lockMode, List<String> jobs, List<String> bSql) {
            String jobsText = jobsList(jobs);
            return new Step(
                    "B",
                    TraceText.get("lk02.step.bLocked", "B", jobName, lockMode, jobsText),
                    stepData(bSql, Map.of("jobs", jobsText)));
        }

        private static Map<String, Object> stepData(List<String> bSql, Map<String, Object> extra) {
            Map<String, Object> data = new LinkedHashMap<>();
            if (!bSql.isEmpty()) {
                data.put("sql", String.join("\n", bSql));
            }
            data.putAll(extra);
            return Map.copyOf(data);
        }

        private static Map<String, Object> failedData(
                List<String> bSql, String exception, String sqlState, Map<String, Object> extra) {
            Map<String, Object> data = new LinkedHashMap<>();
            if (!bSql.isEmpty()) {
                data.put("sql", String.join("\n", bSql));
            }
            data.put("exception", exception);
            data.put("sqlState", sqlState);
            data.putAll(extra);
            return Map.copyOf(data);
        }
    }
}
