package com.javadeeplab.database.propagation.service.impl;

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

import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult;
import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult.Calculation;
import com.javadeeplab.database.propagation.model.TransactionPropagationExperiment;
import com.javadeeplab.database.propagation.service.TransactionPropagationLabService;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.InnerTxBean;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.OuterTxBean;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.PropagationConfig;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.PropagationProbe;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one Spring transaction propagation experiment through real {@code @Transactional} proxies against PostgreSQL.
 * Each run opens a fresh child context (closed in try-with-resources) whose {@code DataSourceTransactionManager} and
 * JDBC demo beans share the application's {@link DataSource}; outer and inner beans are separate proxied beans, so
 * every call crosses a transaction interceptor and nothing is self-invoked. Every experiment gets a fresh UUID run id
 * and writes rows labeled {@code outer} and/or {@code inner} into {@code lab_tx_event}. After the proxied calls
 * return, the service reads the surviving labels for that run id, ALWAYS deletes the run id's rows in a finally block
 * and reports how many rows are left (expected 0). The expected outcomes are Spring's documented propagation
 * semantics, hard-coded per experiment; one OBSERVED note carries the observed propagation state in
 * {@code data.propagation} and a final OBSERVED note carries the checked facts in {@code data.calculations}.
 */
@Service
public class TransactionPropagationLabServiceImpl implements TransactionPropagationLabService {

    static final String SELECT_LABELS = "SELECT label FROM lab_tx_event WHERE run_id = ? ORDER BY id";
    static final String DELETE_RUN = "DELETE FROM lab_tx_event WHERE run_id = ?";
    static final String COUNT_RUN = "SELECT count(*) FROM lab_tx_event WHERE run_id = ?";
    static final String NO_EXCEPTION = "none";
    static final String NO_LABELS = "none";
    static final String ILLEGAL_TRANSACTION_STATE = "IllegalTransactionStateException";
    static final String NESTED_FAILURE = "IllegalStateException";

    private static final String CLASS_NAME = TransactionPropagationLabServiceImpl.class.getName();

    private final JdbcTemplate jdbcTemplate;
    private final TraceRecorder recorder;
    private final PropagationRunner runner;

    @Autowired
    public TransactionPropagationLabServiceImpl(
            DataSource dataSource, JdbcTemplate jdbcTemplate, TraceRecorder recorder) {
        this(jdbcTemplate, recorder, new ChildContextRunner(dataSource));
    }

    TransactionPropagationLabServiceImpl(JdbcTemplate jdbcTemplate, TraceRecorder recorder, PropagationRunner runner) {
        this.jdbcTemplate = jdbcTemplate;
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public TransactionPropagationLabResult run(TransactionPropagationExperiment experiment) {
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

        Map<String, Object> propagation = new LinkedHashMap<>();
        propagation.put("experiment", slug);
        propagation.put("innerMethodRan", observation.innerRan());
        propagation.put("innerTransactionActive", observation.active());
        propagation.put("innerJoinedOuter", observation.joinedOuter());
        propagation.put("innerNewTransaction", observation.newTransaction());
        propagation.put("exception", observation.exception());
        propagation.put("survivingRows", survivingLabels.size());
        propagation.put("survivingLabels", survivingLabels);
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "tx01.experiment.title",
                                slug,
                                observation.active(),
                                observation.exception(),
                                survivingLabels.size()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("tx01.explain." + slug))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("propagation", propagation)));

        List<Calculation> calculations = calculations(experiment, observation, survivingLabels, rowsLeftAfterCleanup);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("tx01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("tx01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(TransactionPropagationLabServiceImpl::asMap)
                                .toList())));
        return new TransactionPropagationLabResult(slug, calculations);
    }

    private int countRows(UUID runId) {
        Long count = jdbcTemplate.queryForObject(COUNT_RUN, Long.class, runId);
        return count == null ? 0 : count.intValue();
    }

    static String methodName(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case REQUIRED -> "required";
            case SUPPORTS -> "supports";
            case MANDATORY -> "mandatory";
            case REQUIRES_NEW -> "requiresNew";
            case NOT_SUPPORTED -> "notSupported";
            case NEVER -> "never";
            case NESTED -> "nested";
        };
    }

    /**
     * Builds the checked facts for one experiment. The expected values are Spring's documented propagation semantics,
     * hard-coded here; every row is exact only when the observed value equals the expected one.
     */
    static List<Calculation> calculations(
            TransactionPropagationExperiment experiment,
            Observation observed,
            List<String> survivingLabels,
            int rowsLeftAfterCleanup) {
        List<Calculation> calculations = new ArrayList<>();
        calculations.add(bool("inner transaction active", observed.active(), expectedActive(experiment)));
        if (checksJoinedOuter(experiment)) {
            calculations.add(bool("inner joined outer", observed.joinedOuter(), expectedJoinedOuter(experiment)));
            calculations.add(
                    bool("inner new transaction", observed.newTransaction(), expectedNewTransaction(experiment)));
        } else if (experiment == TransactionPropagationExperiment.SUPPORTS) {
            calculations.add(bool("inner new transaction", observed.newTransaction(), false));
        }
        calculations.add(text("exception", observed.exception(), expectedException(experiment)));
        calculations.add(number("surviving rows", survivingLabels.size(), expectedSurvivingRows(experiment)));
        calculations.add(text("surviving labels", labels(survivingLabels), expectedLabels(experiment)));
        calculations.add(number("rows left after cleanup", rowsLeftAfterCleanup, 0));
        return List.copyOf(calculations);
    }

    /** REQUIRED, REQUIRES_NEW, NOT_SUPPORTED, NEVER and NESTED are called from an outer @Transactional method. */
    static boolean checksJoinedOuter(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case SUPPORTS, MANDATORY -> false;
            case REQUIRED, REQUIRES_NEW, NOT_SUPPORTED, NEVER, NESTED -> true;
        };
    }

    static boolean expectedActive(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case REQUIRED, REQUIRES_NEW, NESTED -> true;
            case SUPPORTS, MANDATORY, NOT_SUPPORTED, NEVER -> false;
        };
    }

    static boolean expectedJoinedOuter(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case REQUIRED, NESTED -> true;
            case SUPPORTS, MANDATORY, REQUIRES_NEW, NOT_SUPPORTED, NEVER -> false;
        };
    }

    static boolean expectedNewTransaction(TransactionPropagationExperiment experiment) {
        return experiment == TransactionPropagationExperiment.REQUIRES_NEW;
    }

    static String expectedException(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case MANDATORY, NEVER -> ILLEGAL_TRANSACTION_STATE;
            case NESTED -> NESTED_FAILURE;
            case REQUIRED, SUPPORTS, REQUIRES_NEW, NOT_SUPPORTED -> NO_EXCEPTION;
        };
    }

    static int expectedSurvivingRows(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case REQUIRED, MANDATORY, NEVER -> 0;
            case SUPPORTS, REQUIRES_NEW, NOT_SUPPORTED, NESTED -> 1;
        };
    }

    static String expectedLabels(TransactionPropagationExperiment experiment) {
        return switch (experiment) {
            case REQUIRED, MANDATORY, NEVER -> NO_LABELS;
            case SUPPORTS, REQUIRES_NEW, NOT_SUPPORTED -> "inner";
            case NESTED -> "outer";
        };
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
        context.register(PropagationConfig.class);
        context.refresh();
        return context;
    }

    /** Runs one experiment through the proxied beans and returns what the inner method (or the rejection) observed. */
    interface PropagationRunner {

        Observation run(TransactionPropagationExperiment experiment, UUID runId);
    }

    /**
     * What one experiment observed: the inner method's transaction readings and the simple class name of the exception
     * that occurred ({@code none} when nothing was thrown). When MANDATORY or NEVER rejects the call before the inner
     * method body runs, no transaction was ever active for the inner call and all three booleans are false.
     */
    record Observation(
            boolean innerRan, boolean active, boolean joinedOuter, boolean newTransaction, String exception) {}

    /** Opens a child context on the application DataSource, runs the proxied calls and closes the context again. */
    private static final class ChildContextRunner implements PropagationRunner {

        private final DataSource dataSource;

        private ChildContextRunner(DataSource dataSource) {
            this.dataSource = dataSource;
        }

        @Override
        public Observation run(TransactionPropagationExperiment experiment, UUID runId) {
            try (AnnotationConfigApplicationContext context = openContext(dataSource)) {
                OuterTxBean outer = context.getBean(OuterTxBean.class);
                InnerTxBean inner = context.getBean(InnerTxBean.class);
                PropagationProbe probe = context.getBean(PropagationProbe.class);
                String exception = NO_EXCEPTION;
                try {
                    switch (experiment) {
                        case REQUIRED -> outer.requiredThenRollback(runId);
                        case SUPPORTS -> inner.supports(runId);
                        case MANDATORY -> inner.mandatory(runId);
                        case REQUIRES_NEW -> outer.requiresNewThenRollback(runId);
                        case NOT_SUPPORTED -> outer.notSupportedThenRollback(runId);
                        case NEVER -> outer.neverInsideOuter(runId);
                        case NESTED -> outer.nestedWithCatch(runId);
                    }
                } catch (RuntimeException failure) {
                    exception = failure.getClass().getSimpleName();
                }
                if (NO_EXCEPTION.equals(exception) && probe.thrownException() != null) {
                    exception = probe.thrownException();
                }
                return new Observation(
                        probe.ran(), probe.active(), probe.joinedOuter(), probe.newTransaction(), exception);
            }
        }
    }
}
