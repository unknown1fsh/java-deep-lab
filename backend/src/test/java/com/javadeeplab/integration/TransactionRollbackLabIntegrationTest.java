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

import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackInnerBean;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackOuterBean;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackProbe;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackDemoComponents.RollbackTxBean;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * TX-03 (#124): the transaction rollback lab runs all eight rollback-rule experiments through real
 * {@code @Transactional} proxies on PostgreSQL, checks every calculation against Spring's documented semantics and
 * leaves no {@code lab_tx_event} row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class TransactionRollbackLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/rollback/";
    private static final String LAB_ID = "transaction-rollback";
    private static final String SERVICE_CLASS = TransactionRollbackLabServiceImpl.class.getName();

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
    void runtimeExceptionRollsTheTransactionBack() throws Exception {
        String session = session();
        mvc.perform(experiment("runtime-exception", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("runtime-exception"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "IllegalStateException", "IllegalStateException"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "true", "true"))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(
                session, "runtimeException", "runtime-exception", true, "IllegalStateException", 0, List.of(), 5);
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void checkedExceptionCommitsByDefault() throws Exception {
        String session = session();
        mvc.perform(experiment("checked-exception", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("checked-exception"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "LabCheckedException", "LabCheckedException"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "false", "false"))
                .andExpect(row(2, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(3, "surviving labels", "String", "checked-exception", "checked-exception"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(
                session,
                "checkedException",
                "checked-exception",
                false,
                "LabCheckedException",
                1,
                List.of("checked-exception"),
                5);
        assertNoRowsLeft();
    }

    @Test
    void rollbackForRollsBackTheCheckedException() throws Exception {
        String session = session();
        mvc.perform(experiment("rollback-for", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("rollback-for"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "LabCheckedException", "LabCheckedException"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "true", "true"))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "rollbackFor", "rollback-for", true, "LabCheckedException", 0, List.of(), 5);
        assertNoRowsLeft();
    }

    @Test
    void noRollbackForCommitsTheRuntimeException() throws Exception {
        String session = session();
        mvc.perform(experiment("no-rollback-for", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("no-rollback-for"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "IllegalArgumentException", "IllegalArgumentException"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "false", "false"))
                .andExpect(row(2, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(3, "surviving labels", "String", "no-rollback-for", "no-rollback-for"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(
                session,
                "noRollbackFor",
                "no-rollback-for",
                false,
                "IllegalArgumentException",
                1,
                List.of("no-rollback-for"),
                5);
        assertNoRowsLeft();
    }

    @Test
    void caughtInsideCommitsTheRow() throws Exception {
        String session = session();
        mvc.perform(experiment("caught-inside", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("caught-inside"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "none", "none"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "false", "false"))
                .andExpect(row(2, "surviving rows", "Integer", "1", "1"))
                .andExpect(row(3, "surviving labels", "String", "caught-inside", "caught-inside"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "caughtInside", "caught-inside", false, "none", 1, List.of("caught-inside"), 5);
        assertNoRowsLeft();
    }

    @Test
    void unexpectedRollbackThrowsAndDiscardsBothRows() throws Exception {
        String session = session();
        mvc.perform(experiment("unexpected-rollback", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("unexpected-rollback"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "UnexpectedRollbackException", "UnexpectedRollbackException"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "true", "true"))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        TraceEvent observed = assertExperimentNotes(
                session,
                "unexpectedRollback",
                "unexpected-rollback",
                true,
                "UnexpectedRollbackException",
                0,
                List.of(),
                5);
        assertThat(rollback(observed))
                .containsEntry("experiment", "unexpected-rollback")
                .containsEntry("rolledBack", true)
                .containsEntry("survivingLabels", List.of());
        assertNoRowsLeft();
    }

    @Test
    void errorRollsTheTransactionBack() throws Exception {
        String session = session();
        mvc.perform(experiment("error", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("error"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "AssertionError", "AssertionError"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "true", "true"))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "error", "error", true, "AssertionError", 0, List.of(), 5);
        assertNoRowsLeft();
    }

    @Test
    void setRollbackOnlyRollsBackWithoutAnException() throws Exception {
        String session = session();
        mvc.perform(experiment("set-rollback-only", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("set-rollback-only"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "exception", "String", "none", "none"))
                .andExpect(row(1, "transaction rolled back", "Boolean", "true", "true"))
                .andExpect(row(2, "surviving rows", "Integer", "0", "0"))
                .andExpect(row(3, "surviving labels", "String", "none", "none"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));
        assertExperimentNotes(session, "setRollbackOnly", "set-rollback-only", true, "none", 0, List.of(), 5);
        assertNoRowsLeft();
    }

    @Test
    void allExperimentsLeaveNoLabTxEventRowsBehind() throws Exception {
        for (String experiment : List.of(
                "runtime-exception",
                "checked-exception",
                "rollback-for",
                "no-rollback-for",
                "caught-inside",
                "unexpected-rollback",
                "error",
                "set-rollback-only")) {
            mvc.perform(experiment(experiment, session())).andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_tx_event", Long.class))
                .isZero();
    }

    @Test
    void demoBeansLiveOnlyInTheChildContext() {
        assertThat(applicationContext.getBeansOfType(RollbackTxBean.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(RollbackOuterBean.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(RollbackInnerBean.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(RollbackProbe.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(DataSourceTransactionManager.class))
                .isEmpty();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "commit-everything")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/transaction-rollback"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("transaction-rollback"))
                .andExpect(jsonPath("$.title").value("Transaction Rollback Rules Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(8))
                .andExpect(jsonPath("$.scenarios[0].id").value("runtime-exception"))
                .andExpect(jsonPath("$.scenarios[0].title").value("A runtime exception rolls the transaction back"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("HAPPY"))
                .andExpect(jsonPath("$.scenarios[1].id").value("checked-exception"))
                .andExpect(jsonPath("$.scenarios[1].title").value("A checked exception commits by default"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[2].id").value("rollback-for"))
                .andExpect(jsonPath("$.scenarios[3].id").value("no-rollback-for"))
                .andExpect(jsonPath("$.scenarios[4].id").value("caught-inside"))
                .andExpect(jsonPath("$.scenarios[5].id").value("unexpected-rollback"))
                .andExpect(jsonPath("$.scenarios[6].id").value("error"))
                .andExpect(jsonPath("$.scenarios[7].id").value("set-rollback-only"))
                .andExpect(jsonPath("$.scenarios[7].title").value("setRollbackOnly rolls back with no exception"))
                .andExpect(jsonPath("$.scenarios[7].kind").value("FIX"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/transaction-rollback").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Transaction Rollback Kuralları Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Runtime exception transaction'ı geri alır"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Checked exception varsayılan olarak commit eder"))
                .andExpect(jsonPath("$.scenarios[7].title").value("setRollbackOnly exception olmadan geri alır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[5].id").value("tx-rollback"))
                .andExpect(jsonPath("$.groups[9].modules[5].title").value("Transaction Rollback"))
                .andExpect(jsonPath("$.groups[9].modules[5].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[5].laboratoryIds[0]").value("transaction-rollback"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[5].title").value("Transaction Rollback"));
    }

    /** Asserts the two OBSERVED notes of one experiment and returns the rollback observation note. */
    private TraceEvent assertExperimentNotes(
            String session,
            String methodName,
            String slug,
            boolean expectedRolledBack,
            String expectedException,
            int expectedRows,
            List<String> expectedLabels,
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
                .isEqualTo("Rollback experiment " + slug + ": rolled back=" + expectedRolledBack + ", exception="
                        + expectedException + ", " + expectedRows + " row(s) survived");
        assertThat(observed.explanation()).isNotBlank();
        assertThat(observed.data()).containsOnlyKeys("rollback");
        assertThat(rollback(observed))
                .containsOnlyKeys("experiment", "exception", "rolledBack", "survivingRows", "survivingLabels")
                .containsEntry("experiment", slug)
                .containsEntry("exception", expectedException)
                .containsEntry("rolledBack", expectedRolledBack)
                .containsEntry("survivingRows", expectedRows)
                .containsEntry("survivingLabels", expectedLabels);

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " rollback facts; 0 differ from the observed results");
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
        return "rollback-" + UUID.randomUUID().toString().replace("-", "");
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("rollback") || e.data().containsKey("calculations")))
                .toList();
    }

    private long sqlEventCount(String session) {
        String traceId = traceStore.summaries(session, 10).getFirst().traceId();
        return traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> rollback(TraceEvent event) {
        return (Map<String, Object>) event.data().get("rollback");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
