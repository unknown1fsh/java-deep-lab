package com.javadeeplab.database.osiv.service.impl;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.hibernate.LazyInitializationException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.orm.jpa.support.OpenEntityManagerInViewInterceptor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;

import com.javadeeplab.database.nplusone.entity.LabOrder;
import com.javadeeplab.database.nplusone.entity.LabOrderLine;
import com.javadeeplab.database.osiv.dto.OpenInViewLabResult;
import com.javadeeplab.database.osiv.dto.OpenInViewLabResult.Calculation;
import com.javadeeplab.database.osiv.model.OpenInViewExperiment;
import com.javadeeplab.database.osiv.service.OpenInViewLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.persistence.EntityManagerFactory;

/**
 * Runs one open-in-view experiment on the reused read-only JPA-02 tables {@code lab_n1_order} and
 * {@code lab_n1_order_line}. The application keeps {@code spring.jpa.open-in-view: false}, so every "off" experiment
 * simply calls the {@link OpenInViewOrderReader} bean, whose {@code @Transactional(readOnly = true)} methods end their
 * transaction (and close their EntityManager) before the view phase runs. The "on" experiments wrap the same code in
 * Spring's real {@link OpenEntityManagerInViewInterceptor}: {@code preHandle} binds a new EntityManager to the thread
 * for the current {@link ServletWebRequest}, the reader's transaction reuses it and leaves it open, the view phase
 * touches {@code order.getLines().size()} and reads every line's product outside any transaction, and
 * {@code afterCompletion} in a finally block unbinds and closes it again. The SQL of the service phase (inside the
 * reader transaction) and of the view phase (after it ended) is counted separately with the trace SQL events through
 * {@code openInViewSqlCounter}, and the facts are recorded in {@code data.calculations}. {@code osiv-off} touches one
 * lazy collection with OSIV off and gets {@code LazyInitializationException}; {@code osiv-on} wraps the same call in
 * the interceptor and gets 1 hidden SELECT in the view for 2 lines; {@code osiv-on-list} loads ten orders and hides a
 * lazy N+1 of 10 SELECT statements in the view (20 lines); {@code fetch-join} keeps OSIV off and uses
 * {@code LEFT JOIN FETCH} so the view reads all 20 lines with 0 SQL. Every experiment is read-only and always ends
 * with no EntityManager left bound.
 */
@Service
public class OpenInViewLabServiceImpl implements OpenInViewLabService {

    static final long SINGLE_ORDER_ID = 1L;
    static final long FIRST_ORDER_ID = 1L;
    static final long LAST_ORDER_ID = 10L;
    static final int ORDERS_IN_LIST = 10;
    static final int LINES_PER_ORDER = 2;
    static final String NO_EXCEPTION = "none";
    static final String LAZY_EXCEPTION = LazyInitializationException.class.getSimpleName();

    private static final String CLASS_NAME = OpenInViewLabServiceImpl.class.getName();

    private final OpenInViewOrderReader orderReader;
    private final EntityManagerFactory entityManagerFactory;
    private final TraceRecorder recorder;
    private final OpenInViewSqlCounter sqlCounter;

    @Autowired
    public OpenInViewLabServiceImpl(
            OpenInViewOrderReader orderReader,
            EntityManagerFactory entityManagerFactory,
            TraceRecorder recorder,
            OpenInViewSqlCounter sqlCounter) {
        this.orderReader = orderReader;
        this.entityManagerFactory = entityManagerFactory;
        this.recorder = recorder;
        this.sqlCounter = sqlCounter;
    }

    @Override
    public OpenInViewLabResult run(OpenInViewExperiment experiment) {
        Outcome outcome = switch (experiment) {
            case OSIV_OFF -> withoutOsiv(this::loadSingleAndTouch);
            case OSIV_ON -> withOsiv(this::loadSingleAndTouch);
            case OSIV_ON_LIST -> withOsiv(this::loadListAndTouch);
            case FETCH_JOIN -> withoutOsiv(this::loadFetchJoinAndTouch);
        };
        boolean entityManagerLeftBound = TransactionSynchronizationManager.hasResource(entityManagerFactory);
        String slug = experiment.slug();
        String methodName = methodName(experiment);
        recordSteps(slug, methodName, outcome);
        List<Calculation> calculations = calculations(experiment, outcome, entityManagerLeftBound);
        recordChecked(methodName, calculations);
        return new OpenInViewLabResult(slug, calculations);
    }

    /** Service phase: one order loaded by id in the reader's read-only transaction; its lines stay lazy. */
    private Outcome loadSingleAndTouch() {
        return runPhases(() -> List.of(orderReader.findOrder(SINGLE_ORDER_ID)));
    }

    /** Service phase: orders 1..10 loaded in one query ordered by id; their lines stay lazy. */
    private Outcome loadListAndTouch() {
        return runPhases(() -> orderReader.findOrders(FIRST_ORDER_ID, LAST_ORDER_ID));
    }

    /** Service phase: orders 1..10 with LEFT JOIN FETCH, so the lines are already initialized. */
    private Outcome loadFetchJoinAndTouch() {
        return runPhases(() -> orderReader.findOrdersWithLines(FIRST_ORDER_ID, LAST_ORDER_ID));
    }

    /**
     * Runs the service phase (the reader call through its Spring proxy, whose transaction ends when it returns) and
     * then the view phase (plain code outside any transaction), counting the SQL of each phase separately.
     */
    private Outcome runPhases(Supplier<List<LabOrder>> serviceCall) {
        OpenInViewSqlCounter.Meter serviceMeter = sqlCounter.start();
        List<LabOrder> orders = serviceCall.get();
        int serviceStatements = serviceMeter.statements();
        List<String> serviceSample = serviceMeter.sample();

        OpenInViewSqlCounter.Meter viewMeter = sqlCounter.start();
        ViewStep view = touch(orders);
        int viewStatements = viewMeter.statements();
        List<String> viewSample = viewMeter.sample();
        return new Outcome(serviceStatements, serviceSample, view, viewStatements, viewSample);
    }

    /**
     * The view phase: no transaction is started here. It records whether a real transaction is active, then touches
     * {@code order.getLines().size()} and reads each line's product for every order. With OSIV off and a lazy
     * collection of a detached order, the first access throws {@link LazyInitializationException}, which is caught
     * and reported as the outcome instead of failing the request. With OSIV on, the collection initializes through
     * the still-open EntityManager and issues hidden SQL.
     */
    static ViewStep touch(List<LabOrder> orders) {
        boolean transactionActive = TransactionSynchronizationManager.isActualTransactionActive();
        int linesRead = 0;
        List<String> products = new ArrayList<>();
        try {
            for (LabOrder order : orders) {
                List<LabOrderLine> lines = order.getLines();
                linesRead += lines.size();
                for (LabOrderLine line : lines) {
                    products.add(line.getProduct());
                }
            }
            return new ViewStep(orders.size(), linesRead, NO_EXCEPTION, transactionActive, List.copyOf(products));
        } catch (LazyInitializationException failure) {
            return new ViewStep(orders.size(), linesRead, LAZY_EXCEPTION, transactionActive, List.copyOf(products));
        }
    }

    /** Runs the experiment body with OSIV off: no EntityManager is opened around it. */
    private Outcome withoutOsiv(Supplier<Outcome> body) {
        return body.get();
    }

    /**
     * Runs the experiment body with Spring's real {@link OpenEntityManagerInViewInterceptor}. {@code preHandle} binds
     * a new EntityManager to the current request, and {@code afterCompletion} in the finally block always unbinds and
     * closes it, so no EntityManagerHolder stays bound on the thread.
     */
    private Outcome withOsiv(Supplier<Outcome> body) {
        OpenEntityManagerInViewInterceptor interceptor = new OpenEntityManagerInViewInterceptor();
        interceptor.setEntityManagerFactory(entityManagerFactory);
        WebRequest webRequest = currentWebRequest();
        interceptor.preHandle(webRequest);
        try {
            return body.get();
        } finally {
            interceptor.afterCompletion(webRequest, null);
        }
    }

    /**
     * Builds a {@link ServletWebRequest} from the request Spring MVC bound for the current thread in
     * {@link RequestContextHolder}, so the interceptor can store its participate attribute on the real request.
     */
    static WebRequest currentWebRequest() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletAttributes) {
            return new ServletWebRequest(servletAttributes.getRequest(), servletAttributes.getResponse());
        }
        throw new IllegalStateException(
                "The open-in-view lab needs a current servlet request to run the OSIV interceptor");
    }

    private void recordSteps(String slug, String methodName, Outcome outcome) {
        Map<String, Object> serviceData = new LinkedHashMap<>();
        serviceData.put("step", "service");
        serviceData.put("experiment", slug);
        serviceData.put("sqlStatements", outcome.serviceStatements());
        serviceData.put("sample", outcome.serviceSample());
        recordStep(
                methodName,
                TraceText.get("osiv02.service.title", slug, outcome.serviceStatements()),
                "osiv02.explain.service." + slug,
                serviceData);

        Map<String, Object> viewData = new LinkedHashMap<>();
        viewData.put("step", "view");
        viewData.put("experiment", slug);
        viewData.put("sqlStatements", outcome.viewStatements());
        viewData.put("sample", outcome.viewSample());
        viewData.put("orders", outcome.view().orders());
        viewData.put("linesRead", outcome.view().linesRead());
        viewData.put("exception", outcome.view().exception());
        viewData.put("transactionActive", outcome.view().transactionActive());
        viewData.put("products", outcome.view().products());
        recordStep(
                methodName,
                TraceText.get("osiv02.view.title", slug, outcome.viewStatements()),
                "osiv02.explain.view." + slug,
                viewData);
    }

    private void recordStep(String methodName, String title, String explanationKey, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get(explanationKey))
                .status(TraceStatus.SUCCESS)
                .data(Collections.unmodifiableMap(new LinkedHashMap<>(data))));
    }

    private void recordChecked(String methodName, List<Calculation> calculations) {
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("osiv02.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("osiv02.explain.checked"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(OpenInViewLabServiceImpl::asMap)
                                .toList())));
    }

    /**
     * Builds the checked facts of one experiment from what the service and view phases really observed. The expected
     * values are Hibernate's behaviour for these LAZY collections (no {@code @BatchSize}, no {@code @Fetch} and no
     * global batch fetch size): OSIV off throws LazyInitializationException on the first lazy access; OSIV on issues
     * one SELECT per uninitialized collection when the view touches it; JOIN FETCH issues none.
     */
    static List<Calculation> calculations(
            OpenInViewExperiment experiment, Outcome outcome, boolean entityManagerLeftBound) {
        Expectations expected = expectations(experiment);
        return List.of(
                number("service SQL", outcome.serviceStatements(), expected.serviceStatements()),
                number("view SQL", outcome.viewStatements(), expected.viewStatements()),
                text("view exception", outcome.view().exception(), expected.exception()),
                number("lines read in view", outcome.view().linesRead(), expected.linesRead()),
                number("orders loaded", outcome.view().orders(), expected.orders()),
                bool("transaction active in view", outcome.view().transactionActive(), false),
                bool("EntityManager left bound", entityManagerLeftBound, false));
    }

    static Expectations expectations(OpenInViewExperiment experiment) {
        return switch (experiment) {
            case OSIV_OFF -> new Expectations(1, 0, LAZY_EXCEPTION, 0, 1);
            case OSIV_ON -> new Expectations(1, 1, NO_EXCEPTION, LINES_PER_ORDER, 1);
            case OSIV_ON_LIST ->
                new Expectations(1, ORDERS_IN_LIST, NO_EXCEPTION, ORDERS_IN_LIST * LINES_PER_ORDER, ORDERS_IN_LIST);
            case FETCH_JOIN -> new Expectations(1, 0, NO_EXCEPTION, ORDERS_IN_LIST * LINES_PER_ORDER, ORDERS_IN_LIST);
        };
    }

    static String methodName(OpenInViewExperiment experiment) {
        return switch (experiment) {
            case OSIV_OFF -> "osivOff";
            case OSIV_ON -> "osivOn";
            case OSIV_ON_LIST -> "osivOnList";
            case FETCH_JOIN -> "fetchJoin";
        };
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

    /** What the view phase observed: orders handed to it, lines read, exception name, transaction state and products. */
    record ViewStep(int orders, int linesRead, String exception, boolean transactionActive, List<String> products) {}

    /** What one experiment observed across its two phases. */
    record Outcome(
            int serviceStatements,
            List<String> serviceSample,
            ViewStep view,
            int viewStatements,
            List<String> viewSample) {}

    /** The expected values of one experiment. */
    record Expectations(int serviceStatements, int viewStatements, String exception, int linesRead, int orders) {}
}
