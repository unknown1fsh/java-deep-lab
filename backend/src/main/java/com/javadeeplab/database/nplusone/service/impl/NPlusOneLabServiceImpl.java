package com.javadeeplab.database.nplusone.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.hibernate.Session;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult;
import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult.Calculation;
import com.javadeeplab.database.nplusone.dto.OrderLineCount;
import com.javadeeplab.database.nplusone.entity.LabOrder;
import com.javadeeplab.database.nplusone.model.NPlusOneLabExperiment;
import com.javadeeplab.database.nplusone.repository.LabOrderRepository;
import com.javadeeplab.database.nplusone.service.NPlusOneLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Runs one N+1 query experiment against the real Hibernate session on PostgreSQL inside a read-only
 * {@link TransactionTemplate}, and counts the SQL statements that actually reached the JDBC driver through the
 * datasource-proxy. Experiment 1 (BREAK) loads 100 orders and touches each lazy {@code lines} collection in a loop:
 * one SELECT for the orders plus one SELECT per order, 101 statements. Experiments 2 to 5 fix it: JOIN FETCH,
 * {@code @EntityGraph}, session-level batch fetching with {@code Session.setFetchBatchSize(25)} and a constructor
 * expression DTO projection. One OBSERVED note carries the strategy, the real statement count and a sample of the SQL
 * in {@code data.queries}; a final OBSERVED note carries the checked facts in {@code data.calculations}. Every
 * experiment is read-only, so the seeded {@code lab_n1_order} and {@code lab_n1_order_line} rows never change.
 */
@Service
public class NPlusOneLabServiceImpl implements NPlusOneLabService {

    static final int ORDERS = 100;
    static final int LINES = 200;
    static final int BATCH_SIZE = 25;

    static final String ALL_ORDERS = "SELECT o FROM LabOrder o ORDER BY o.id";
    static final String ORDERS_WITH_LINES = "SELECT DISTINCT o FROM LabOrder o LEFT JOIN FETCH o.lines ORDER BY o.id";
    static final String LINE_COUNTS = "SELECT new " + OrderLineCount.class.getName()
            + "(o.id, count(l)) FROM LabOrder o LEFT JOIN o.lines l GROUP BY o.id ORDER BY o.id";

    private static final String CLASS_NAME = NPlusOneLabServiceImpl.class.getName();

    @PersistenceContext
    private EntityManager entityManager;

    private final LabOrderRepository orderRepository;
    private final TransactionTemplate transactionTemplate;
    private final TraceRecorder recorder;
    private final SqlCounter sqlCounter;

    @Autowired
    public NPlusOneLabServiceImpl(
            LabOrderRepository orderRepository,
            PlatformTransactionManager transactionManager,
            TraceRecorder recorder,
            SqlCounter sqlCounter) {
        this.orderRepository = orderRepository;
        this.transactionTemplate = readOnly(transactionManager);
        this.recorder = recorder;
        this.sqlCounter = sqlCounter;
    }

    NPlusOneLabServiceImpl(
            EntityManager entityManager,
            LabOrderRepository orderRepository,
            PlatformTransactionManager transactionManager,
            TraceRecorder recorder,
            SqlCounter sqlCounter) {
        this(orderRepository, transactionManager, recorder, sqlCounter);
        this.entityManager = entityManager;
    }

    private static TransactionTemplate readOnly(PlatformTransactionManager transactionManager) {
        TransactionTemplate template = new TransactionTemplate(transactionManager);
        template.setReadOnly(true);
        return template;
    }

    @Override
    public NPlusOneLabResult run(NPlusOneLabExperiment experiment) {
        SqlCounter.Meter meter = sqlCounter.start();
        Observed observed = switch (experiment) {
            case NAIVE_LOOP -> transactionTemplate.execute(status -> naiveLoop());
            case JOIN_FETCH -> transactionTemplate.execute(status -> joinFetch());
            case ENTITY_GRAPH -> transactionTemplate.execute(status -> entityGraph());
            case BATCH_SIZE -> transactionTemplate.execute(status -> batchSize());
            case DTO_PROJECTION -> transactionTemplate.execute(status -> dtoProjection());
        };
        int statements = meter.statements();
        List<String> sample = meter.sample();
        String slug = experiment.slug();
        String methodName = methodName(experiment);

        Map<String, Object> queries = new LinkedHashMap<>();
        queries.put("strategy", slug);
        queries.put("statements", statements);
        queries.put("sample", sample);
        recorder.record(TraceRecorder.event(
                        EventType.NOTE, Layer.SERVICE, TraceText.get("jpa02.queries.title", slug, statements))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("jpa02.explain." + slug))
                .status(TraceStatus.SUCCESS)
                .data(Map.of("queries", queries)));

        List<Calculation> calculations = List.of(
                number("SQL statements", statements, expectedStatements(experiment)),
                number("orders loaded", observed.orders(), ORDERS),
                number("order lines loaded", observed.lines(), LINES));
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("jpa02.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("jpa02.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(NPlusOneLabServiceImpl::asMap).toList())));
        return new NPlusOneLabResult(slug, calculations);
    }

    /** Experiment 1 (BREAK): one SELECT for the 100 orders, then one lazy SELECT per order for its lines. */
    private Observed naiveLoop() {
        return loadAndCount(
                entityManager.createQuery(ALL_ORDERS, LabOrder.class).getResultList());
    }

    /** Experiment 2 (FIX): LEFT JOIN FETCH fills the collections while the single order query runs. */
    private Observed joinFetch() {
        return loadAndCount(
                entityManager.createQuery(ORDERS_WITH_LINES, LabOrder.class).getResultList());
    }

    /** Experiment 3 (FIX): the repository @EntityGraph fetch plan joins the lines in one query. */
    private Observed entityGraph() {
        return loadAndCount(orderRepository.findAllWithLines());
    }

    /** Experiment 4 (FIX): session batch fetching loads the collections in IN (...) groups of 25. */
    private Observed batchSize() {
        entityManager.unwrap(Session.class).setFetchBatchSize(BATCH_SIZE);
        return loadAndCount(
                entityManager.createQuery(ALL_ORDERS, LabOrder.class).getResultList());
    }

    /** Experiment 5 (FIX): a constructor expression returns rows of counts without loading any entity. */
    private Observed dtoProjection() {
        List<OrderLineCount> counts =
                entityManager.createQuery(LINE_COUNTS, OrderLineCount.class).getResultList();
        int lines =
                counts.stream().mapToInt(count -> count.lineCount().intValue()).sum();
        return new Observed(counts.size(), lines);
    }

    private static Observed loadAndCount(List<LabOrder> orders) {
        int lines = orders.stream().mapToInt(order -> order.getLines().size()).sum();
        return new Observed(orders.size(), lines);
    }

    static int expectedStatements(NPlusOneLabExperiment experiment) {
        return switch (experiment) {
            case NAIVE_LOOP -> 1 + ORDERS;
            case JOIN_FETCH, ENTITY_GRAPH, DTO_PROJECTION -> 1;
            case BATCH_SIZE -> 1 + (ORDERS + BATCH_SIZE - 1) / BATCH_SIZE;
        };
    }

    private static String methodName(NPlusOneLabExperiment experiment) {
        return switch (experiment) {
            case NAIVE_LOOP -> "naiveLoop";
            case JOIN_FETCH -> "joinFetch";
            case ENTITY_GRAPH -> "entityGraph";
            case BATCH_SIZE -> "batchSize";
            case DTO_PROJECTION -> "dtoProjection";
        };
    }

    private static Calculation number(String expression, long value, long expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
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

    private record Observed(int orders, int lines) {}
}
