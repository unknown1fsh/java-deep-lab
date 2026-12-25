package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.javadeeplab.database.osiv.service.impl.OpenInViewLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import jakarta.persistence.EntityManagerFactory;

/**
 * NEW-02 (#138): the open-in-view lab runs on the reused read-only JPA-02 tables {@code lab_n1_order} (100 orders) and
 * {@code lab_n1_order_line} (2 lines per order) with {@code spring.jpa.open-in-view} still false. The "on" cases wrap
 * the experiment in Spring's real {@code OpenEntityManagerInViewInterceptor} called programmatically around the
 * current servlet request, so the SQL of the service and view phases is counted separately from the trace SQL events:
 * {@code osiv-off} throws LazyInitializationException in the view, {@code osiv-on} runs 1 hidden SELECT for 2 lines,
 * {@code osiv-on-list} hides a lazy N+1 of 10 SELECT statements for 10 orders (20 lines), and {@code fetch-join} loads
 * both orders and lines in the service so the view runs no SQL. Every experiment ends with no EntityManagerHolder left
 * bound on the thread and changes no row.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class OpenInViewLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/open-in-view/";
    private static final String LAB_ID = "open-in-view";
    private static final String SERVICE_CLASS = OpenInViewLabServiceImpl.class.getName();
    private static final List<String> SLUGS = List.of("osiv-off", "osiv-on", "osiv-on-list", "fetch-join");
    private static final String LAZY_EXCEPTION = "LazyInitializationException";
    private static final String NO_EXCEPTION = "none";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Autowired
    private Environment environment;

    @Test
    @Timeout(30)
    void openInViewStaysOffGloballyForTheApplication() {
        assertThat(environment.getProperty("spring.jpa.open-in-view", Boolean.class))
                .isFalse();
        assertThat(environment.getProperty("spring.jpa.properties.hibernate.default_batch_fetch_size"))
                .isNull();
    }

    @Test
    @Timeout(30)
    void osivOffThrowsLazyInitializationExceptionInTheViewWithNoViewSql() throws Exception {
        String session = session();
        mvc.perform(experiment("osiv-off", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("osiv-off"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "service SQL", "Integer", "1", "1"))
                .andExpect(row(1, "view SQL", "Integer", "0", "0"))
                .andExpect(row(2, "view exception", "String", LAZY_EXCEPTION, LAZY_EXCEPTION))
                .andExpect(row(3, "lines read in view", "Integer", "0", "0"))
                .andExpect(row(4, "orders loaded", "Integer", "1", "1"))
                .andExpect(row(5, "transaction active in view", "Boolean", "false", "false"))
                .andExpect(row(6, "EntityManager left bound", "Boolean", "false", "false"));
        assertNoEntityManagerBound();

        List<TraceEvent> events = assertExperimentNotes(session, "osivOff");
        TraceEvent service = events.get(0);
        assertThat(service.title())
                .isEqualTo("Open-in-view experiment osiv-off: service phase ran 1 SQL statement(s)"
                        + " inside the read-only transaction");
        assertThat(service.data())
                .containsOnlyKeys("step", "experiment", "sqlStatements", "sample")
                .containsEntry("step", "service")
                .containsEntry("experiment", "osiv-off")
                .containsEntry("sqlStatements", 1);
        assertThat(sample(service)).hasSize(1);
        assertThat(sample(service).get(0).toLowerCase(Locale.ROOT)).contains("lab_n1_order");

        TraceEvent view = events.get(1);
        assertThat(view.title())
                .isEqualTo("Open-in-view experiment osiv-off: view phase ran 0 SQL statement(s)"
                        + " after the transaction ended");
        assertThat(view.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "sqlStatements",
                        "sample",
                        "orders",
                        "linesRead",
                        "exception",
                        "transactionActive",
                        "products")
                .containsEntry("step", "view")
                .containsEntry("experiment", "osiv-off")
                .containsEntry("sqlStatements", 0)
                .containsEntry("orders", 1)
                .containsEntry("linesRead", 0)
                .containsEntry("exception", LAZY_EXCEPTION)
                .containsEntry("transactionActive", false);
        assertThat(sample(view)).isEmpty();
        assertThat(products(view)).isEmpty();
        assertThat(sqlEventCount(session)).isEqualTo(1);
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void osivOnRunsOneHiddenSelectInTheViewForTwoLines() throws Exception {
        String session = session();
        mvc.perform(experiment("osiv-on", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("osiv-on"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "service SQL", "Integer", "1", "1"))
                .andExpect(row(1, "view SQL", "Integer", "1", "1"))
                .andExpect(row(2, "view exception", "String", NO_EXCEPTION, NO_EXCEPTION))
                .andExpect(row(3, "lines read in view", "Integer", "2", "2"))
                .andExpect(row(4, "orders loaded", "Integer", "1", "1"))
                .andExpect(row(5, "transaction active in view", "Boolean", "false", "false"))
                .andExpect(row(6, "EntityManager left bound", "Boolean", "false", "false"));
        assertNoEntityManagerBound();

        List<TraceEvent> events = assertExperimentNotes(session, "osivOn");
        TraceEvent service = events.get(0);
        assertThat(service.title())
                .isEqualTo("Open-in-view experiment osiv-on: service phase ran 1 SQL statement(s)"
                        + " inside the read-only transaction");
        assertThat(service.data())
                .containsOnlyKeys("step", "experiment", "sqlStatements", "sample")
                .containsEntry("step", "service")
                .containsEntry("experiment", "osiv-on")
                .containsEntry("sqlStatements", 1);
        assertThat(sample(service)).hasSize(1);
        assertThat(sample(service).get(0).toLowerCase(Locale.ROOT))
                .contains("lab_n1_order")
                .doesNotContain("lab_n1_order_line");

        TraceEvent view = events.get(1);
        assertThat(view.title())
                .isEqualTo("Open-in-view experiment osiv-on: view phase ran 1 SQL statement(s)"
                        + " after the transaction ended");
        assertThat(view.data())
                .containsEntry("step", "view")
                .containsEntry("experiment", "osiv-on")
                .containsEntry("sqlStatements", 1)
                .containsEntry("orders", 1)
                .containsEntry("linesRead", 2)
                .containsEntry("exception", NO_EXCEPTION)
                .containsEntry("transactionActive", false);
        assertThat(sample(view)).hasSize(1);
        assertThat(sample(view).get(0).toLowerCase(Locale.ROOT)).contains("lab_n1_order_line");
        assertThat(products(view)).containsExactly("Product 1-1", "Product 1-2");
        assertThat(sqlEventCount(session)).isEqualTo(2);
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void osivOnWithTenOrdersHidesATenSelectNPlusOneInTheView() throws Exception {
        String session = session();
        mvc.perform(experiment("osiv-on-list", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("osiv-on-list"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "service SQL", "Integer", "1", "1"))
                .andExpect(row(1, "view SQL", "Integer", "10", "10"))
                .andExpect(row(2, "view exception", "String", NO_EXCEPTION, NO_EXCEPTION))
                .andExpect(row(3, "lines read in view", "Integer", "20", "20"))
                .andExpect(row(4, "orders loaded", "Integer", "10", "10"))
                .andExpect(row(5, "transaction active in view", "Boolean", "false", "false"))
                .andExpect(row(6, "EntityManager left bound", "Boolean", "false", "false"));
        assertNoEntityManagerBound();

        List<TraceEvent> events = assertExperimentNotes(session, "osivOnList");
        assertThat(events.get(0).title())
                .isEqualTo("Open-in-view experiment osiv-on-list: service phase ran 1 SQL statement(s)"
                        + " inside the read-only transaction");
        assertThat(sample(events.get(0))).hasSize(1);
        assertThat(sample(events.get(0)).get(0).toLowerCase(Locale.ROOT))
                .contains("lab_n1_order")
                .doesNotContain("lab_n1_order_line");

        TraceEvent view = events.get(1);
        assertThat(view.title())
                .isEqualTo("Open-in-view experiment osiv-on-list: view phase ran 10 SQL statement(s)"
                        + " after the transaction ended");
        assertThat(view.data())
                .containsEntry("step", "view")
                .containsEntry("experiment", "osiv-on-list")
                .containsEntry("sqlStatements", 10)
                .containsEntry("orders", 10)
                .containsEntry("linesRead", 20)
                .containsEntry("exception", NO_EXCEPTION)
                .containsEntry("transactionActive", false);
        assertThat(sample(view)).hasSize(3);
        assertThat(sample(view))
                .allSatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).contains("lab_n1_order_line"));
        assertThat(products(view)).hasSize(20);
        assertThat(sqlEventCount(session)).isEqualTo(11);
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(30)
    void fetchJoinLoadsTenOrdersAndTwentyLinesInTheServiceSoTheViewRunsNoSql() throws Exception {
        String session = session();
        mvc.perform(experiment("fetch-join", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("fetch-join"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "service SQL", "Integer", "1", "1"))
                .andExpect(row(1, "view SQL", "Integer", "0", "0"))
                .andExpect(row(2, "view exception", "String", NO_EXCEPTION, NO_EXCEPTION))
                .andExpect(row(3, "lines read in view", "Integer", "20", "20"))
                .andExpect(row(4, "orders loaded", "Integer", "10", "10"))
                .andExpect(row(5, "transaction active in view", "Boolean", "false", "false"))
                .andExpect(row(6, "EntityManager left bound", "Boolean", "false", "false"));
        assertNoEntityManagerBound();

        List<TraceEvent> events = assertExperimentNotes(session, "fetchJoin");
        TraceEvent service = events.get(0);
        assertThat(service.title())
                .isEqualTo("Open-in-view experiment fetch-join: service phase ran 1 SQL statement(s)"
                        + " inside the read-only transaction");
        assertThat(sample(service)).hasSize(1);
        assertThat(sample(service).get(0).toLowerCase(Locale.ROOT))
                .contains("lab_n1_order")
                .contains("lab_n1_order_line");

        TraceEvent view = events.get(1);
        assertThat(view.title())
                .isEqualTo("Open-in-view experiment fetch-join: view phase ran 0 SQL statement(s)"
                        + " after the transaction ended");
        assertThat(view.data())
                .containsEntry("step", "view")
                .containsEntry("experiment", "fetch-join")
                .containsEntry("sqlStatements", 0)
                .containsEntry("orders", 10)
                .containsEntry("linesRead", 20)
                .containsEntry("exception", NO_EXCEPTION)
                .containsEntry("transactionActive", false);
        assertThat(sample(view)).isEmpty();
        assertThat(products(view)).hasSize(20);
        assertThat(sqlEventCount(session)).isEqualTo(1);
        assertAllCalculationsExact(session);
    }

    @Test
    @Timeout(90)
    void everyExperimentLeavesNoEntityManagerBoundAndKeepsTheSeedUnchanged() throws Exception {
        for (String slug : SLUGS) {
            mvc.perform(experiment(slug, session())).andExpect(status().isOk());
            assertNoEntityManagerBound();
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_n1_order", Long.class))
                .isEqualTo(100L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_n1_order_line", Long.class))
                .isEqualTo(200L);
        assertThat(jdbcTemplate.queryForObject("SELECT sum(quantity) FROM lab_n1_order_line", Long.class))
                .isEqualTo(300L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_n1_order_line WHERE order_id < 1" + " OR order_id > 100", Long.class))
                .isZero();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "osiv-sometimes")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/open-in-view"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("open-in-view"))
                .andExpect(jsonPath("$.title").value("Open-in-View Lab"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios.length()").value(4))
                .andExpect(jsonPath("$.scenarios[0].id").value("osiv-off"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("osiv-on"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[2].id").value("osiv-on-list"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[3].id").value("fetch-join"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("FIX"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/open-in-view").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Open-in-View Labı"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("OSIV kapalı: transaction bittikten sonra lazy koleksiyona dokunmak"
                                + " LazyInitializationException fırlatır"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("10 siparişle OSIV açık: görünüm 10 SELECT ifadelik bir N+1 sorgusunu gizler"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("Serviste JOIN FETCH: görünüm 20 satırı 0 SQL ile okur ve OSIV kapalı kalır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[11].id").value("jpa-open-in-view"))
                .andExpect(jsonPath("$.groups[9].modules[11].title").value("Open Session in View"))
                .andExpect(jsonPath("$.groups[9].modules[11].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[11].laboratoryIds[0]").value("open-in-view"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[11].title").value("Open Session in View"))
                .andExpect(jsonPath("$.groups[9].modules[11].description")
                        .value("Open Session in View (spring.jpa.open-in-view): transaction bittikten sonra"
                                + " lazy yükleme, OSIV kapalı ve açıkken, görünümde gizli N+1 sorguları ve"
                                + " çözüm olarak JOIN FETCH, gerçek PostgreSQL üzerinde sayılır"));
    }

    private void assertNoEntityManagerBound() {
        assertThat(TransactionSynchronizationManager.hasResource(entityManagerFactory))
                .isFalse();
    }

    /** Asserts the service, view and checked OBSERVED notes of one experiment and returns them in order. */
    private List<TraceEvent> assertExperimentNotes(String session, String methodName) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(3);
        for (int i = 0; i < 2; i++) {
            TraceEvent step = events.get(i);
            assertThat(step.eventType()).isEqualTo(EventType.NOTE);
            assertThat(step.layer()).isEqualTo(Layer.SERVICE);
            assertThat(step.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(step.className()).isEqualTo(SERVICE_CLASS);
            assertThat(step.methodName()).isEqualTo(methodName);
            assertThat(step.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(step.title()).isNotBlank();
            assertThat(step.explanation()).isNotBlank();
            assertThat(step.data()).containsKey("step");
        }
        assertThat(events.get(0).data()).containsEntry("step", "service");
        assertThat(events.get(1).data()).containsEntry("step", "view");

        TraceEvent checked = events.get(2);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 open-in-view facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(7);
        return events;
    }

    /** Only the lab's own events: the checked notes, whose data carries the calculations. */
    private List<TraceEvent> checkedEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
    }

    private void assertAllCalculationsExact(String session) {
        List<TraceEvent> checked = checkedEvents(session);
        assertThat(checked).hasSize(1);
        for (TraceEvent event : checked) {
            assertThat(calculationRows(event)).isNotEmpty().allSatisfy(row -> {
                assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
                assertThat(row).containsEntry("exact", true);
                assertThat(row.get("value")).isEqualTo(row.get("expected"));
            });
        }
    }

    private long sqlEventCount(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    private static RequestBuilder experiment(String slug, String session) {
        return get(BASE + slug)
                .header("X-Lab-Session", session)
                .header("X-Lab-Id", LAB_ID)
                .header("X-Lab-Scenario", slug);
    }

    private static ResultMatcher row(int index, String expression, String type, String value, String expected) {
        return result -> {
            jsonPath("$.calculations[" + index + "].expression")
                    .value(expression)
                    .match(result);
            jsonPath("$.calculations[" + index + "].type").value(type).match(result);
            jsonPath("$.calculations[" + index + "].value").value(value).match(result);
            jsonPath("$.calculations[" + index + "].expected").value(expected).match(result);
            jsonPath("$.calculations[" + index + "].exact").value(true).match(result);
        };
    }

    private static String session() {
        return "open-in-view-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("step") || e.data().containsKey("calculations")))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> sample(TraceEvent event) {
        return (List<String>) event.data().get("sample");
    }

    @SuppressWarnings("unchecked")
    private static List<String> products(TraceEvent event) {
        return (List<String>) event.data().get("products");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
