package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.InnerTxBean;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.OuterTxBean;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationDemoComponents.PropagationProbe;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * TX-01 (#120): the transaction propagation lab runs all seven Spring propagation types through real
 * {@code @Transactional} proxies on PostgreSQL, checks every calculation against Spring's documented semantics and
 * leaves no {@code lab_tx_event} row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class TransactionPropagationLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/propagation/";
    private static final String LAB_ID = "transaction-propagation";
    private static final String SERVICE_CLASS = TransactionPropagationLabServiceImpl.class.getName();
    private static final String ILLEGAL_STATE = "IllegalTransactionStateException";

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
    private ApplicationContext applicationContext;

    @Test
    void requiredJoinsTheOuterTransactionAndBothRowsRollBack() throws Exception {
        String session = session();
        mvc.perform(experiment("required", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("required"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "inner transaction active", "Boolean", "true", "true"))
                .andExpect(row(1, "inner joined outer", "Boolean", "true", "true"))
                .andExpect(row(2, "inner new transaction", "Boolean", "false", "false"))
                .andExpect(row(3, "exception", "String", "none", "none"))
                .andExpect(row(4, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(5, "surviving labels", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "required", "required", true, "none", 0, 7);
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void supportsWithoutOuterTransactionAutoCommitsTheInnerRow() throws Exception {
        String session = session();
        mvc.perform(experiment("supports", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("supports"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "inner transaction active", "Boolean", "false", "false"))
                .andExpect(row(1, "inner new transaction", "Boolean", "false", "false"))
                .andExpect(row(2, "exception", "String", "none", "none"))
                .andExpect(row(3, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(4, "surviving labels", "String", "inner", "inner"))
                .andExpect(row(5, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "supports", "supports", false, "none", 1, 6);
        assertNoRowsLeft();
    }

    @Test
    void mandatoryWithoutOuterTransactionIsRejectedBeforeWriting() throws Exception {
        String session = session();
        mvc.perform(experiment("mandatory", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("mandatory"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "inner transaction active", "Boolean", "false", "false"))
                .andExpect(row(1, "exception", "String", ILLEGAL_STATE, ILLEGAL_STATE))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "mandatory", "mandatory", false, ILLEGAL_STATE, 0, 5);
        assertNoRowsLeft();
    }

    @Test
    void requiresNewKeepsItsCommittedRowWhenTheOuterRollsBack() throws Exception {
        String session = session();
        mvc.perform(experiment("requires-new", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("requires-new"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "inner transaction active", "Boolean", "true", "true"))
                .andExpect(row(1, "inner joined outer", "Boolean", "false", "false"))
                .andExpect(row(2, "inner new transaction", "Boolean", "true", "true"))
                .andExpect(row(3, "exception", "String", "none", "none"))
                .andExpect(row(4, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(5, "surviving labels", "String", "inner", "inner"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        TraceEvent observed = assertExperimentNotes(session, "requiresNew", "requires-new", true, "none", 1, 7);
        assertThat(propagation(observed))
                .containsEntry("innerJoinedOuter", false)
                .containsEntry("innerNewTransaction", true)
                .containsEntry("survivingLabels", List.of("inner"));
        assertNoRowsLeft();
    }

    @Test
    void notSupportedSuspendsTheOuterTransactionAndKeepsItsAutoCommittedRow() throws Exception {
        String session = session();
        mvc.perform(experiment("not-supported", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("not-supported"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "inner transaction active", "Boolean", "false", "false"))
                .andExpect(row(1, "inner joined outer", "Boolean", "false", "false"))
                .andExpect(row(2, "inner new transaction", "Boolean", "false", "false"))
                .andExpect(row(3, "exception", "String", "none", "none"))
                .andExpect(row(4, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(5, "surviving labels", "String", "inner", "inner"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "notSupported", "not-supported", false, "none", 1, 7);
        assertNoRowsLeft();
    }

    @Test
    void neverInsideAnOuterTransactionThrowsAndRollsBackEverything() throws Exception {
        String session = session();
        mvc.perform(experiment("never", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("never"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "inner transaction active", "Boolean", "false", "false"))
                .andExpect(row(1, "inner joined outer", "Boolean", "false", "false"))
                .andExpect(row(2, "inner new transaction", "Boolean", "false", "false"))
                .andExpect(row(3, "exception", "String", ILLEGAL_STATE, ILLEGAL_STATE))
                .andExpect(row(4, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(5, "surviving labels", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "never", "never", false, ILLEGAL_STATE, 0, 7);
        assertNoRowsLeft();
    }

    @Test
    void nestedRollsBackOnlyItsSavepointAndTheOuterRowSurvives() throws Exception {
        String session = session();
        mvc.perform(experiment("nested", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("nested"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "inner transaction active", "Boolean", "true", "true"))
                .andExpect(row(1, "inner joined outer", "Boolean", "true", "true"))
                .andExpect(row(2, "inner new transaction", "Boolean", "false", "false"))
                .andExpect(row(3, "exception", "String", "IllegalStateException", "IllegalStateException"))
                .andExpect(row(4, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(5, "surviving labels", "String", "outer", "outer"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "nested", "nested", true, "IllegalStateException", 1, 7);
        assertNoRowsLeft();
    }

    @Test
    void allExperimentsLeaveNoLabTxEventRowsBehind() throws Exception {
        for (String experiment :
                List.of("required", "supports", "mandatory", "requires-new", "not-supported", "never", "nested")) {
            mvc.perform(experiment(experiment, session())).andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_tx_event", Long.class))
                .isZero();
    }

    @Test
    void demoBeansLiveOnlyInTheChildContext() {
        assertThat(applicationContext.getBeansOfType(OuterTxBean.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(InnerTxBean.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(PropagationProbe.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(DataSourceTransactionManager.class))
                .isEmpty();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "round-trip")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/transaction-propagation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("transaction-propagation"))
                .andExpect(jsonPath("$.title").value("Transaction Propagation Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(7))
                .andExpect(jsonPath("$.scenarios[0].id").value("required"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("REQUIRED joins the outer transaction and rolls back with it"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[1].id").value("supports"))
                .andExpect(jsonPath("$.scenarios[2].id").value("mandatory"))
                .andExpect(jsonPath("$.scenarios[3].id").value("requires-new"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("REQUIRES_NEW commits the inner row even when the outer rolls back"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[4].id").value("not-supported"))
                .andExpect(jsonPath("$.scenarios[5].id").value("never"))
                .andExpect(jsonPath("$.scenarios[6].id").value("nested"))
                .andExpect(jsonPath("$.scenarios[6].title")
                        .value("NESTED rolls back only the inner row through a savepoint"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/transaction-propagation").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Transaction Yayılımı Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("REQUIRED dış transaction'a katılır ve onunla birlikte geri alınır"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("REQUIRES_NEW outer geri alınsa bile iç satırı commit eder"))
                .andExpect(jsonPath("$.scenarios[6].title")
                        .value("NESTED yalnızca iç satırı savepoint aracılığıyla geri alır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[3].id").value("tx-propagation"))
                .andExpect(jsonPath("$.groups[9].modules[3].title").value("Transaction Propagation"))
                .andExpect(jsonPath("$.groups[9].modules[3].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[3].laboratoryIds[0]").value("transaction-propagation"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[3].title").value("Transaction Yayılımı"));
    }

    /** Asserts the two OBSERVED notes of one experiment and returns the propagation observation note. */
    private TraceEvent assertExperimentNotes(
            String session,
            String methodName,
            String slug,
            boolean expectedActive,
            String expectedException,
            int expectedRows,
            int expectedFacts) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(2);
        TraceEvent observed = events.get(0);
        assertThat(observed.eventType()).isEqualTo(EventType.NOTE);
        assertThat(observed.layer()).isEqualTo(Layer.SERVICE);
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.className()).isEqualTo(SERVICE_CLASS);
        assertThat(observed.methodName()).isEqualTo(methodName);
        assertThat(observed.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(observed.title())
                .isEqualTo("Propagation experiment " + slug + ": inner transaction active=" + expectedActive
                        + ", exception=" + expectedException + ", " + expectedRows + " row(s) survived");
        assertThat(observed.explanation()).isNotBlank();
        assertThat(observed.data()).containsOnlyKeys("propagation");
        Map<String, Object> propagation = propagation(observed);
        assertThat(propagation)
                .containsOnlyKeys(
                        "experiment",
                        "innerMethodRan",
                        "innerTransactionActive",
                        "innerJoinedOuter",
                        "innerNewTransaction",
                        "exception",
                        "survivingRows",
                        "survivingLabels")
                .containsEntry("experiment", slug)
                .containsEntry("innerTransactionActive", expectedActive)
                .containsEntry("exception", expectedException)
                .containsEntry("survivingRows", expectedRows);

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " propagation facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        return observed;
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_tx_event", Long.class))
                .isZero();
    }

    private static org.springframework.test.web.servlet.RequestBuilder experiment(String slug, String session) {
        return get(BASE + slug)
                .header("X-Lab-Session", session)
                .header("X-Lab-Id", LAB_ID)
                .header("X-Lab-Scenario", slug);
    }

    private static org.springframework.test.web.servlet.ResultMatcher row(
            int index, String expression, String type, String value, String expected) {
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
        return "tab-" + UUID.randomUUID().toString().replace("-", "");
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("propagation") || e.data().containsKey("calculations")))
                .toList();
    }

    private long sqlEventCount(String session) {
        String traceId = traceStore.summaries(session, 10).getFirst().traceId();
        return traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> propagation(TraceEvent event) {
        return (Map<String, Object>) event.data().get("propagation");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
