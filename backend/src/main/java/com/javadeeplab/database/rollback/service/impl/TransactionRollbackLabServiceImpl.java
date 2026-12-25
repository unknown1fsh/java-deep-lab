package com.javadeeplab.database.rollback.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult;
import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult.Calculation;
import com.javadeeplab.database.rollback.model.TransactionRollbackExperiment;
import com.javadeeplab.database.rollback.service.TransactionRollbackLabService;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackConfig;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackOuterBean;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackProbe;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackTxBean;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one Spring transaction rollback-rule experiment through real {@code @Transactional} proxies against
 * PostgreSQL. Each run opens a fresh child context (closed in try-with-resources) whose
 * {@code DataSourceTransactionManager} and JDBC demo beans share the application's {@link DataSource}; the outer and
 * inner beans of the unexpected-rollback experiment are separate proxied beans, so every call crosses a transaction
 * interceptor and nothing is self-invoked. Every experiment gets a fresh UUID run id and writes rows into
 * {@code lab_tx_event}. After the proxied calls return, the service reads the surviving labels for that run id, ALWAYS
 * deletes the run id's rows in a finally block and reports how many rows are left (expected 0). The expected outcomes
 * are Spring's documented rollback rules, hard-coded per experiment; one OBSERVED note carries the observed rollback
 * outcome in {@code data.rollback} and a final OBSERVED note carries the checked facts in {@code data.calculations}.
 */
@Service
public class TransactionRollbackLabServiceImpl implements TransactionRollbackLabService {

    static final String SELECT_LABELS = "SELECT label FROM lab_tx_event WHERE run_id = ? ORDER BY id";
    static final String DELETE_RUN = "DELETE FROM lab_tx_event WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_tx_event WHERE run_id = ?";
    static final String NO_EXCEPTION = "none";
    static final String NO_LABELS = "none";

    private static final String CLASS_NAME = TransactionRollbackLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final RollbackRunner runner;

    @Autowired
    public TransactionRollbackLabServiceImpl(DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder) {
        this(jdbcTemplate, recorder, new ChildContextRunner(dataSource));
    }

    TransactionRollbackLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, RollbackRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public TransactionRollbackLabResult run(TransactionRollbackExperiment experiment) {
        UUID runId = UUID.randomUUID();
        Observation observation;
        List<String> survivingLabels = List.of();
        try {
            observation = runner.run(experiment, runId);
            survivingLabels = jdbcTemplate.queryForList(SELECT_LABELS, String.class, runId);
        } finally {
            jdbcTemplate.update(DELETE_RUN, runId);
        }
        int rowsLeftAfterCleanup = countRows(runId);

        String slug = experiment.slug();
        String methodName = methodName(experiment);

        Map<String, Object> rollback = new LinkedHashMap<>();
        rollback.put("experiment", slug);
        rollback.put("exception", observation.exception());
        rollback.put("rolledBack", observation.rolledBack());
        rollback.put("survivingRows", survivingLabels.size());
        rollback.put("survivingLabels", survivingLabels);
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "tx03.experiment.title",
                                slug,
                                observation.rolledBack(),
                                observation.exception(),
                                survivingLabels.size()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("tx03.explain." + slug))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("rollback", rollback)));

        List<Calculation> calculations = calculations(experiment, observation, survivingLabels, rowsLeftAfterCleanup);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("tx03.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("tx03.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(TransactionRollbackLabServiceImpl::asMap)
                                .toList())));
        return new TransactionRollbackLabResult(slug, calculations);
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(TransactionRollbackExperiment experiment) {
        return switch (experiment) {
            case RUNTIME_EXCEPTION -> "runtimeException";
            case CHECKED_EXCEPTION -> "checkedException";
            case ROLLBACK_FOR -> "rollbackFor";
            case NO_ROLLBACK_FOR -> "noRollbackFor";
            case CAUGHT_INSIDE -> "caughtInside";
            case UNEXPECTED_ROLLBACK -> "unexpectedRollback";
            case ERROR -> "error";
            case SET_ROLLBACK_ONLY -> "setRollbackOnly";
        };
    }

    /**
     * Builds the checked facts for one experiment. The expected values are Spring's documented rollback rules,
     * hard-coded here; every row is exact only when the observed value equals the expected one.
     */
    static List<Calculation> calculations(
            TransactionRollbackExperiment experiment,
            Observation observed,
            List<String> survivingLabels,
            int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(text("exception", observed.exception(), expectedException(experiment)));
        calculations.add(bool("transaction rolled back", observed.rolledBack(), expectedRolledBack(experiment)));
        calculations.add(number("surviving rows", survivingLabels.size(), expectedSurvivingRows(experiment)));
        calculations.add(text("surviving labels", labels(survivingLabels), expectedLabels(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    static String expectedException(TransactionRollbackExperiment experiment) {
        return switch (experiment) {
            case RUNTIME_EXCEPTION -> "IllegalStateException";
            case CHECKED_EXCEPTION, ROLLBACK_FOR -> "LabCheckedException";
            case NO_ROLLBACK_FOR -> "IllegalArgumentException";
            case UNEXPECTED_ROLLBACK -> "UnexpectedRollbackException";
            case ERROR -> "AssertionError";
            case CAUGHT_INSIDE, SET_ROLLBACK_ONLY -> NO_EXCEPTION;
        };
    }

    static boolean expectedRolledBack(TransactionRollbackExperiment experiment) {
        return switch (experiment) {
            case CHECKED_EXCEPTION, NO_ROLLBACK_FOR, CAUGHT_INSIDE -> false;
            case RUNTIME_EXCEPTION, ROLLBACK_FOR, UNEXPECTED_ROLLBACK, ERROR, SET_ROLLBACK_ONLY -> true;
        };
    }

    static int expectedSurvivingRows(TransactionRollbackExperiment experiment) {
        return expectedRolledBack(experiment) ? 0 : 1;
    }

    static String expectedLabels(TransactionRollbackExperiment experiment) {
        return expectedRolledBack(experiment) ? NO_LABELS : experiment.slug();
    }

    private static String labels(List<String> survivingLabels) {
        return survivingLabels.isEmpty() ? NO_LABELS : String.join(", ", survivingLabels);
    }

    private static Calculation number(String expression, long value, long expected) {
        String actual = String.valueOf(value);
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

    /** Opens a fresh child context with the lab config and demo beans; closing it discards all per-run state. */
    static AnnotationConfigApplicationContext openContext(DataSource dataSource) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        context.getBeanFactory().registerSingleton("dataSource", dataSource);
        context.register(RollbackConfig.class);
        context.refresh();
        return context;
    }

    /** Runs one experiment through the proxied beans and returns whether the transaction rolled back and what threw. */
    interface RollbackRunner {

        Observation run(TransactionRollbackExperiment experiment, UUID runId);
    }

    /**
     * What one experiment observed: whether the transaction has been rolled back (from the transaction
     * synchronization's real completion status) and the simple class name of the exception that reached the caller
     * ({@code none} when nothing was thrown).
     */
    record Observation(boolean rolledBack, String exception) {}

    /** Opens a child context on the application DataSource, runs the proxied calls and closes the context again. */
    private static final class ChildContextRunner implements RollbackRunner {

        private final DataSource dataSource;

        private ChildContextRunner(DataSource dataSource) {
            this.dataSource = dataSource;
        }

        @Override
        public Observation run(TransactionRollbackExperiment experiment, UUID runId) {
            try (AnnotationConfigApplicationContext context = openContext(dataSource)) {
                RollbackTxBean txBean = context.getBean(RollbackTxBean.class);
                RollbackOuterBean outer = context.getBean(RollbackOuterBean.class);
                RollbackProbe probe = context.getBean(RollbackProbe.class);
                String exception = NO_EXCEPTION;
                try {
                    switch (experiment) {
                        case RUNTIME_EXCEPTION -> txBean.runtimeException(runId);
                        case CHECKED_EXCEPTION -> txBean.checkedException(runId);
                        case ROLLBACK_FOR -> txBean.rollbackFor(runId);
                        case NO_ROLLBACK_FOR -> txBean.noRollbackFor(runId);
                        case CAUGHT_INSIDE -> txBean.caughtInside(runId);
                        case UNEXPECTED_ROLLBACK -> outer.writeThenCallFailingInner(runId);
                        case ERROR -> txBean.error(runId);
                        case SET_ROLLBACK_ONLY -> txBean.setRollbackOnly(runId);
                    }
                } catch (Throwable failure) {
                    // Captures checked exceptions, runtime exceptions and the AssertionError thrown on purpose.
                    exception = failure.getClass().getSimpleName();
                }
                return new Observation(probe.rolledBack(), exception);
            }
        }
    }
}
