package com.javadeeplab.database.optimistic.service.impl;

import java.sql.Connection;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

import org.hibernate.Session;
import org.hibernate.SessionFactory;
import org.hibernate.StaleObjectStateException;
import org.hibernate.StatelessSession;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.EntityManagerFactoryUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult;
import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult.Calculation;
import com.javadeeplab.database.optimistic.entity.LabUnversionedStock;
import com.javadeeplab.database.optimistic.entity.LabVersionedStock;
import com.javadeeplab.database.optimistic.model.OptimisticLockingExperiment;
import com.javadeeplab.database.optimistic.service.OptimisticLockingLabService;
import com.javadeeplab.database.optimistic.service.impl.OptimisticSqlCapture.SqlStatement;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;

/**
 * Runs one optimistic locking experiment against PostgreSQL with detached entity copies and the application's JPA
 * transaction manager inside {@link TransactionTemplate}s. Every experiment gets a fresh UUID run id and seeds one
 * {@code lab_lk_stock} row with stock 10 and version 0. Users A and B each read the row in their own short read-only
 * transaction and keep the detached entity; A then writes stock - 3 in its own transaction and commits, and B writes
 * its stale copy (stock - 4) in its own transaction. Each write runs a Hibernate stateless update on the transaction's
 * connection, so {@code EntityManager.merge} cannot reject a stale detached version before any SQL. Without
 * {@code @Version} B's UPDATE matches the row by id only, overwrites A and leaves stock 6 (lost update). With {@code @Version} Hibernate adds {@code and version=?} to the
 * UPDATE, 0 rows match, an optimistic lock exception is raised and stock stays 7 with version 1; the retry experiment
 * then re-reads stock 7 version 1, applies -4 and commits stock 3 version 2; version-sql captures the SQL text of B's
 * failed UPDATE from the trace SQL events and reports 0 affected rows. The service reads the final row with a fresh
 * query, always deletes the run id rows in a finally block and records one OBSERVED note per step plus a final checked
 * note with {@code data.calculations}; the expected values are hard-coded per experiment.
 */
@Service
public class OptimisticLockingLabServiceImpl implements OptimisticLockingLabService {

    static final String INSERT_RETURNING_ID =
            "INSERT INTO lab_lk_stock (run_id, product, stock) VALUES (?, ?, ?) RETURNING id";
    static final String SELECT_FINAL = "SELECT stock, version FROM lab_lk_stock WHERE id = ?";
    static final String DELETE_RUN = "DELETE FROM lab_lk_stock WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_lk_stock WHERE run_id = ?";

    static final String PRODUCT = "widget";
    static final int INITIAL_STOCK = 10;
    static final int A_TAKE = 3;
    static final int B_TAKE = 4;
    static final String NO_EXCEPTION = "none";
    static final String OPTIMISTIC_LOCK_EXCEPTION = "OptimisticLockException";

    private static final Pattern VERSION_PREDICATE = Pattern.compile("\\bversion\\s*=\\s*\\?");

    private static final String CLASS_NAME = OptimisticLockingLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public OptimisticLockingLabServiceImpl(
            EntityManagerFactory entityManagerFactory,
            PlatformTransactionManager transactionManager,
            JdbcTemplate jdbcTemplate,
            TraceRecorder recorder,
            OptimisticSqlCapture sqlCapture) {
        this(jdbcTemplate, recorder, new JpaExperimentRunner(entityManagerFactory, transactionManager, sqlCapture));
    }

    OptimisticLockingLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, ExperimentRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public OptimisticLockingLabResult run(OptimisticLockingExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        FinalState finalState;
        try {
            long id = seed(runId);
            observation = runner.run(experiment, runId, id);
            finalState = readFinalState(id);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);
        for (Step step : observation.steps()) {
            recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, step.title())
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(TraceText.get("lk01.step.explanation"))
                    .status(TraceStatus.SUCCESS)
                    .data(step.data()));
        }
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("lk01.step.final", finalState.stock(), finalState.version()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("lk01.step.explanation"))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("lockingStep", "final")));

        List<Calculation> calculations = calculations(experiment, observation, finalState, rowsLeftAfterCleanup);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("lk01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("lk01.explain." + slug))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(OptimisticLockingLabServiceImpl::asMap)
                                .toList())));
        return new OptimisticLockingLabResult(slug, calculations);
    }

    private long seed(UUID runId) {
        Long id = jdbcTemplate.queryForObject(INSERT_RETURNING_ID, Long.class, runId, PRODUCT, INITIAL_STOCK);
        if (id == null) {
            throw new IllegalStateException("Seeding lab_lk_stock returned no id");
        }
        return id;
    }

    private FinalState readFinalState(long id) {
        Map<String, Object> row = jdbcTemplate.queryForMap(SELECT_FINAL, id);
        return new FinalState(((Number) row.get("stock")).intValue(), ((Number) row.get("version")).longValue());
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(OptimisticLockingExperiment experiment) {
        return switch (experiment) {
            case WITHOUT_VERSION -> "withoutVersion";
            case WITH_VERSION -> "withVersion";
            case RETRY -> "retry";
            case VERSION_SQL -> "versionSql";
        };
    }

    /**
     * Builds the checked facts for one experiment. The expected values are Hibernate's documented optimistic locking
     * behaviour, hard-coded here; every row is exact only when the observed value equals the expected one.
     */
    static List<Calculation> calculations(
            OptimisticLockingExperiment experiment,
            Observation observed,
            FinalState finalState,
            int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(number("A read stock", observed.aReadStock(), INITIAL_STOCK));
        calculations.add(number("A read version", observed.aReadVersion(), 0));
        calculations.add(number("B read stock", observed.bReadStock(), INITIAL_STOCK));
        calculations.add(number("B read version", observed.bReadVersion(), 0));
        calculations.add(number("A written stock", observed.aWrittenStock(), expectedAWrittenStock()));
        calculations.add(number("A written version", observed.aWrittenVersion(), expectedAWrittenVersion(experiment)));
        calculations.add(text("B exception", observed.bException(), expectedBException(experiment)));
        calculations.add(number("B attempts", observed.bAttempts(), expectedBAttempts(experiment)));
        if (experiment == OptimisticLockingExperiment.RETRY) {
            calculations.add(number("B re-read stock", observed.bRereadStock(), 7));
            calculations.add(number("B re-read version", observed.bRereadVersion(), 1));
        }
        if (experiment == OptimisticLockingExperiment.VERSION_SQL) {
            calculations.add(number("rows updated by B", observed.bRowsUpdated(), 0));
            calculations.add(
                    bool("B update uses version predicate", usesVersionPredicate(observed.bUpdateSql()), true));
        }
        calculations.add(number("final stock", finalState.stock(), expectedFinalStock(experiment)));
        calculations.add(number("final version", finalState.version(), expectedFinalVersion(experiment)));
        calculations.add(bool("lost update", lostUpdate(observed, finalState), expectedLostUpdate(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    static int expectedAWrittenStock() {
        return INITIAL_STOCK - A_TAKE;
    }

    static long expectedAWrittenVersion(OptimisticLockingExperiment experiment) {
        return experiment == OptimisticLockingExperiment.WITHOUT_VERSION ? 0 : 1;
    }

    static String expectedBException(OptimisticLockingExperiment experiment) {
        return experiment == OptimisticLockingExperiment.WITHOUT_VERSION ? NO_EXCEPTION : OPTIMISTIC_LOCK_EXCEPTION;
    }

    static int expectedBAttempts(OptimisticLockingExperiment experiment) {
        return experiment == OptimisticLockingExperiment.RETRY ? 2 : 1;
    }

    static int expectedFinalStock(OptimisticLockingExperiment experiment) {
        return switch (experiment) {
            case WITHOUT_VERSION -> INITIAL_STOCK - B_TAKE;
            case WITH_VERSION, VERSION_SQL -> INITIAL_STOCK - A_TAKE;
            case RETRY -> INITIAL_STOCK - A_TAKE - B_TAKE;
        };
    }

    static long expectedFinalVersion(OptimisticLockingExperiment experiment) {
        return switch (experiment) {
            case WITHOUT_VERSION -> 0;
            case WITH_VERSION, VERSION_SQL -> 1;
            case RETRY -> 2;
        };
    }

    static boolean expectedLostUpdate(OptimisticLockingExperiment experiment) {
        return experiment == OptimisticLockingExperiment.WITHOUT_VERSION;
    }

    static boolean lostUpdate(Observation observation, FinalState finalState) {
        return NO_EXCEPTION.equals(observation.bException())
                && finalState.stock() != observation.aWrittenStock() - B_TAKE;
    }

    static String normalizeSql(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    static boolean usesVersionPredicate(String sql) {
        return VERSION_PREDICATE.matcher(normalizeSql(sql)).find();
    }

    static boolean isOptimisticLockFailure(String exception) {
        return exception != null && (exception.contains("Optimistic") || exception.contains("Stale"));
    }

    private static SqlStatement findStockUpdate(List<SqlStatement> statements) {
        for (SqlStatement statement : statements) {
            String normalized = normalizeSql(statement.sql());
            if (normalized.startsWith("update") && normalized.contains("lab_lk_stock")) {
                return statement;
            }
        }
        return null;
    }

    private static int rowsUpdatedFallback(String exception) {
        return isOptimisticLockFailure(exception) ? 0 : -1;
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

    /** Runs one experiment against PostgreSQL and returns what it observed before the fresh final query. */
    interface ExperimentRunner {

        Observation run(OptimisticLockingExperiment experiment, UUID runId, long id);
    }

    /** One observed step: the user that acted, the localized title shown in the trace and the note data. */
    record Step(String actor, String title, Map<String, Object> data) {}

    /**
     * What one experiment observed before the fresh final query: A's and B's reads, A's committed write, B's failure
     * (or {@code none}), how many times B wrote, B's re-read in the retry experiment, the captured SQL and affected
     * rows of B's failed UPDATE in version-sql, and the recorded steps.
     */
    record Observation(
            int aReadStock,
            long aReadVersion,
            int bReadStock,
            long bReadVersion,
            int aWrittenStock,
            long aWrittenVersion,
            String bException,
            int bAttempts,
            Integer bRereadStock,
            Long bRereadVersion,
            String bUpdateSql,
            Integer bRowsUpdated,
            List<Step> steps) {}

    /** The final database row read with a fresh query after all writes. */
    record FinalState(int stock, long version) {}

    /** What a write transaction returned after its flush and commit: the managed entity's stock and version. */
    private record Written(int stock, long version) {}

    /** Runs the experiments on the application JPA transaction manager inside short read-only and write templates. */
    private static final class JpaExperimentRunner implements ExperimentRunner {

        private final EntityManagerFactory entityManagerFactory;
        private final TransactionTemplate readOnlyTemplate;
        private final TransactionTemplate writeTemplate;
        private final OptimisticSqlCapture sqlCapture;

        private JpaExperimentRunner(
                EntityManagerFactory entityManagerFactory,
                PlatformTransactionManager transactionManager,
                OptimisticSqlCapture sqlCapture) {
            this.entityManagerFactory = entityManagerFactory;
            this.readOnlyTemplate = new TransactionTemplate(transactionManager);
            this.readOnlyTemplate.setReadOnly(true);
            this.writeTemplate = new TransactionTemplate(transactionManager);
            this.sqlCapture = sqlCapture;
        }

        @Override
        public Observation run(OptimisticLockingExperiment experiment, UUID runId, long id) {
            return switch (experiment) {
                case WITHOUT_VERSION -> withoutVersion(id);
                case WITH_VERSION -> withVersion(id, false);
                case RETRY -> retry(id);
                case VERSION_SQL -> withVersion(id, true);
            };
        }

        private Observation withoutVersion(long id) {
            List<Step> steps = new ArrayList<>();
            LabUnversionedStock aRead = readUnversioned(id);
            steps.add(readStep("A", aRead.getStock(), aRead.getVersion()));
            LabUnversionedStock bRead = readUnversioned(id);
            steps.add(readStep("B", bRead.getStock(), bRead.getVersion()));
            int aReadStock = aRead.getStock();
            long aReadVersion = aRead.getVersion();
            int bReadStock = bRead.getStock();
            long bReadVersion = bRead.getVersion();

            Written aWritten = writeUnversioned(aRead, A_TAKE);
            steps.add(writeStep("A", aWritten));

            String bException = NO_EXCEPTION;
            try {
                Written bWritten = writeUnversioned(bRead, B_TAKE);
                steps.add(staleCommitStep("B", bWritten));
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                steps.add(staleFailedStep("B", bReadStock - B_TAKE, bReadVersion, bException, Map.of()));
            }
            return new Observation(
                    aReadStock,
                    aReadVersion,
                    bReadStock,
                    bReadVersion,
                    aWritten.stock(),
                    aWritten.version(),
                    bException,
                    1,
                    null,
                    null,
                    null,
                    null,
                    List.copyOf(steps));
        }

        private Observation withVersion(long id, boolean captureSql) {
            List<Step> steps = new ArrayList<>();
            LabVersionedStock aRead = readVersioned(id);
            steps.add(readStep("A", aRead.getStock(), aRead.getVersion()));
            LabVersionedStock bRead = readVersioned(id);
            steps.add(readStep("B", bRead.getStock(), bRead.getVersion()));
            int aReadStock = aRead.getStock();
            long aReadVersion = aRead.getVersion();
            int bReadStock = bRead.getStock();
            long bReadVersion = bRead.getVersion();

            Written aWritten = writeVersioned(aRead, A_TAKE);
            steps.add(writeStep("A", aWritten));

            String bException = NO_EXCEPTION;
            String bUpdateSql = null;
            Integer bRowsUpdated = null;
            OptimisticSqlCapture.Meter meter = captureSql ? sqlCapture.start() : null;
            try {
                Written bWritten = writeVersioned(bRead, B_TAKE);
                steps.add(staleCommitStep("B", bWritten));
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                Map<String, Object> data = new LinkedHashMap<>();
                if (meter != null) {
                    SqlStatement update = findStockUpdate(meter.statements());
                    if (update != null) {
                        bUpdateSql = update.sql();
                        bRowsUpdated =
                                update.affectedRows() != null ? update.affectedRows() : rowsUpdatedFallback(bException);
                    } else {
                        bRowsUpdated = rowsUpdatedFallback(bException);
                    }
                    data.put("versionPredicate", usesVersionPredicate(bUpdateSql));
                    if (bUpdateSql != null) {
                        data.put("sql", bUpdateSql);
                    }
                    if (bRowsUpdated != null) {
                        data.put("rowsUpdated", bRowsUpdated);
                    }
                }
                steps.add(staleFailedStep("B", bReadStock - B_TAKE, bReadVersion, bException, data));
            }
            return new Observation(
                    aReadStock,
                    aReadVersion,
                    bReadStock,
                    bReadVersion,
                    aWritten.stock(),
                    aWritten.version(),
                    bException,
                    1,
                    null,
                    null,
                    bUpdateSql,
                    bRowsUpdated,
                    List.copyOf(steps));
        }

        private Observation retry(long id) {
            List<Step> steps = new ArrayList<>();
            LabVersionedStock aRead = readVersioned(id);
            steps.add(readStep("A", aRead.getStock(), aRead.getVersion()));
            LabVersionedStock bRead = readVersioned(id);
            steps.add(readStep("B", bRead.getStock(), bRead.getVersion()));
            int aReadStock = aRead.getStock();
            long aReadVersion = aRead.getVersion();
            int bReadStock = bRead.getStock();
            long bReadVersion = bRead.getVersion();

            Written aWritten = writeVersioned(aRead, A_TAKE);
            steps.add(writeStep("A", aWritten));

            String bException = NO_EXCEPTION;
            int attempts = 1;
            Integer rereadStock = null;
            Long rereadVersion = null;
            try {
                Written bWritten = writeVersioned(bRead, B_TAKE);
                steps.add(staleCommitStep("B", bWritten));
            } catch (RuntimeException failure) {
                bException = failure.getClass().getSimpleName();
                steps.add(staleFailedStep("B", bReadStock - B_TAKE, bReadVersion, bException, Map.of()));
                LabVersionedStock reread = readVersioned(id);
                rereadStock = reread.getStock();
                rereadVersion = reread.getVersion();
                steps.add(step("B", TraceText.get("lk01.step.reread", "B", rereadStock, rereadVersion)));
                Written retryWritten = writeVersioned(reread, B_TAKE);
                attempts = 2;
                steps.add(writeStep("B", retryWritten));
            }
            return new Observation(
                    aReadStock,
                    aReadVersion,
                    bReadStock,
                    bReadVersion,
                    aWritten.stock(),
                    aWritten.version(),
                    bException,
                    attempts,
                    rereadStock,
                    rereadVersion,
                    null,
                    null,
                    List.copyOf(steps));
        }

        private LabVersionedStock readVersioned(long id) {
            return readOnlyTemplate.execute(status -> {
                EntityManager entityManager = transactionalEntityManager();
                LabVersionedStock stock = entityManager.find(LabVersionedStock.class, id);
                if (stock == null) {
                    throw new IllegalStateException("Stock row " + id + " was not found");
                }
                return stock;
            });
        }

        private LabUnversionedStock readUnversioned(long id) {
            return readOnlyTemplate.execute(status -> {
                EntityManager entityManager = transactionalEntityManager();
                LabUnversionedStock stock = entityManager.find(LabUnversionedStock.class, id);
                if (stock == null) {
                    throw new IllegalStateException("Stock row " + id + " was not found");
                }
                return stock;
            });
        }

        /**
         * Writes a detached versioned copy through a stateless Hibernate session on the transaction's connection.
         * {@code EntityManager.merge} compares the detached version with the loaded row and fails before any SQL;
         * {@code StatelessSession.update} executes the versioned UPDATE ... WHERE id = ? AND version = ? directly,
         * so a stale version affects 0 rows and Hibernate raises its stale-state failure, which is wrapped as the JPA
         * OptimisticLockException.
         */
        private Written writeVersioned(LabVersionedStock detached, int take) {
            return writeTemplate.execute(status -> {
                detached.setStock(detached.getStock() - take);
                try {
                    statelessUpdate(detached);
                } catch (StaleObjectStateException stale) {
                    throw new OptimisticLockException(stale);
                }
                return new Written(detached.getStock(), detached.getVersion());
            });
        }

        private Written writeUnversioned(LabUnversionedStock detached, int take) {
            return writeTemplate.execute(status -> {
                detached.setStock(detached.getStock() - take);
                statelessUpdate(detached);
                return new Written(detached.getStock(), detached.getVersion());
            });
        }

        /**
         * Writes a detached entity through a stateless Hibernate session bound to the transaction's JDBC connection,
         * so the UPDATE runs inside the {@link TransactionTemplate} transaction and the entity mapping decides whether
         * the version column is part of the SET and WHERE clauses.
         */
        private void statelessUpdate(Object detached) {
            EntityManager entityManager = transactionalEntityManager();
            Session session = entityManager.unwrap(Session.class);
            SessionFactory sessionFactory = session.getSessionFactory();
            Connection connection = session.doReturningWork(returned -> returned);
            try (StatelessSession statelessSession = sessionFactory.openStatelessSession(connection)) {
                statelessSession.update(detached);
            }
        }

        private EntityManager transactionalEntityManager() {
            EntityManager entityManager = EntityManagerFactoryUtils.getTransactionalEntityManager(entityManagerFactory);
            if (entityManager == null) {
                throw new IllegalStateException("No transactional EntityManager is bound to this thread");
            }
            return entityManager;
        }

        private static Step readStep(String actor, int stock, long version) {
            return step(actor, TraceText.get("lk01.step.read", actor, stock, version));
        }

        private static Step writeStep(String actor, Written written) {
            return step(actor, TraceText.get("lk01.step.write", actor, written.stock(), written.version()));
        }

        private static Step staleCommitStep(String actor, Written written) {
            return step(actor, TraceText.get("lk01.step.staleCommit", actor, written.stock(), written.version()));
        }

        private static Step staleFailedStep(
                String actor, int staleStock, long staleVersion, String exception, Map<String, Object> extra) {
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("lockingStep", actor);
            data.putAll(extra);
            return new Step(
                    actor,
                    TraceText.get("lk01.step.staleFailed", actor, staleStock, staleVersion, exception),
                    Map.copyOf(data));
        }

        private static Step step(String actor, String title) {
            return new Step(actor, title, Map.of("lockingStep", actor));
        }
    }
}
