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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultMatcher;

import com.javadeeplab.database.isolation.service.impl.TransactionIsolationLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * TX-02 (#122): the transaction isolation lab runs all nine PostgreSQL MVCC experiments with two JDBC connections A
 * and B on one thread, checks every calculation against PostgreSQL's documented isolation semantics and leaves no
 * {@code lab_iso_account} row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class TransactionIsolationLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/isolation/";
    private static final String LAB_ID = "transaction-isolation";
    private static final String SERVICE_CLASS = TransactionIsolationLabServiceImpl.class.getName();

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

    @Test
    void dirtyReadSeesNoDirtyReadAtReadUncommitted() throws Exception {
        String session = session();
        mvc.perform(experiment("dirty-read", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("dirty-read"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "A isolation level", "String", "READ UNCOMMITTED", "READ UNCOMMITTED"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A read", "Integer", "100", "100"))
                .andExpect(row(3, "anomaly observed", "Boolean", "false", "false"))
                .andExpect(row(4, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(5, "rows left after cleanup", "Integer", "0", "0"));
        List<TraceEvent> events = assertNotes(
                session,
                "dirtyRead",
                "dirty-read",
                List.of(
                        "A begins at READ UNCOMMITTED",
                        "B begins at READ COMMITTED",
                        "B updates balance to 500 without committing",
                        "A reads 100",
                        "B rolls back",
                        "A commits"),
                6);
        assertThat(events.get(0).data()).containsEntry("isolationStep", "A");
        assertThat(events.get(2).data()).containsEntry("isolationStep", "B");
        assertThat(events.get(3).data()).containsEntry("isolationStep", "A");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void nonRepeatableReadCommitsTheAnomaly() throws Exception {
        String session = session();
        mvc.perform(experiment("non-repeatable-read-committed", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("non-repeatable-read-committed"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "A isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A first read", "Integer", "100", "100"))
                .andExpect(row(3, "A second read", "Integer", "200", "200"))
                .andExpect(row(4, "anomaly observed", "Boolean", "true", "true"))
                .andExpect(row(5, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void nonRepeatableReadIsPreventedAtRepeatableRead() throws Exception {
        String session = session();
        mvc.perform(experiment("non-repeatable-read-repeatable", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("non-repeatable-read-repeatable"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "A isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A first read", "Integer", "100", "100"))
                .andExpect(row(3, "A second read", "Integer", "100", "100"))
                .andExpect(row(4, "anomaly observed", "Boolean", "false", "false"))
                .andExpect(row(5, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void phantomReadAppearsAtReadCommitted() throws Exception {
        String session = session();
        mvc.perform(experiment("phantom-read-committed", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("phantom-read-committed"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "A isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A first count", "Integer", "2", "2"))
                .andExpect(row(3, "A second count", "Integer", "3", "3"))
                .andExpect(row(4, "anomaly observed", "Boolean", "true", "true"))
                .andExpect(row(5, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void phantomReadIsPreventedAtRepeatableRead() throws Exception {
        String session = session();
        mvc.perform(experiment("phantom-read-repeatable", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("phantom-read-repeatable"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "A isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A first count", "Integer", "2", "2"))
                .andExpect(row(3, "A second count", "Integer", "2", "2"))
                .andExpect(row(4, "anomaly observed", "Boolean", "false", "false"))
                .andExpect(row(5, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void lostUpdateHappensAtReadCommitted() throws Exception {
        String session = session();
        mvc.perform(experiment("lost-update-committed", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("lost-update-committed"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "A isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(1, "B isolation level", "String", "READ COMMITTED", "READ COMMITTED"))
                .andExpect(row(2, "A read", "Integer", "100", "100"))
                .andExpect(row(3, "B read", "Integer", "100", "100"))
                .andExpect(row(4, "final balance", "Integer", "120", "120"))
                .andExpect(row(5, "anomaly observed", "Boolean", "true", "true"))
                .andExpect(row(6, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(7, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void lostUpdateFailsWithSqlState40001AtRepeatableRead() throws Exception {
        String session = session();
        mvc.perform(experiment("lost-update-repeatable", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("lost-update-repeatable"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "A isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(1, "B isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(2, "A read", "Integer", "100", "100"))
                .andExpect(row(3, "B read", "Integer", "100", "100"))
                .andExpect(row(4, "final balance", "Integer", "110", "110"))
                .andExpect(row(5, "anomaly observed", "Boolean", "false", "false"))
                .andExpect(row(6, "SQLSTATE", "String", "40001", "40001"))
                .andExpect(row(7, "rows left after cleanup", "Integer", "0", "0"));
        assertNotes(
                session,
                "lostUpdateRepeatable",
                "lost-update-repeatable",
                List.of(
                        "A begins at REPEATABLE READ",
                        "B begins at REPEATABLE READ",
                        "A reads 100",
                        "B reads 100",
                        "A updates balance to 110",
                        "A commits",
                        "B update fails with SQLSTATE 40001",
                        "B rolls back"),
                8);
        assertNoRowsLeft();
    }

    @Test
    void writeSkewHappensAtRepeatableRead() throws Exception {
        String session = session();
        mvc.perform(experiment("write-skew-repeatable", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("write-skew-repeatable"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "A isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(1, "B isolation level", "String", "REPEATABLE READ", "REPEATABLE READ"))
                .andExpect(row(2, "A on-call count", "Integer", "2", "2"))
                .andExpect(row(3, "B on-call count", "Integer", "2", "2"))
                .andExpect(row(4, "final on-call count", "Integer", "0", "0"))
                .andExpect(row(5, "anomaly observed", "Boolean", "true", "true"))
                .andExpect(row(6, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(7, "rows left after cleanup", "Integer", "0", "0"));
        assertNoRowsLeft();
    }

    @Test
    void writeSkewFailsWithSqlState40001AtSerializable() throws Exception {
        String session = session();
        mvc.perform(experiment("write-skew-serializable", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("write-skew-serializable"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "A isolation level", "String", "SERIALIZABLE", "SERIALIZABLE"))
                .andExpect(row(1, "B isolation level", "String", "SERIALIZABLE", "SERIALIZABLE"))
                .andExpect(row(2, "A on-call count", "Integer", "2", "2"))
                .andExpect(row(3, "B on-call count", "Integer", "2", "2"))
                .andExpect(row(4, "final on-call count", "Integer", "1", "1"))
                .andExpect(row(5, "anomaly observed", "Boolean", "false", "false"))
                .andExpect(row(6, "SQLSTATE", "String", "40001", "40001"))
                .andExpect(row(7, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = labEvents(session);
        assertThat(events).isNotEmpty();
        TraceEvent checked = events.getLast();
        List<Map<String, Object>> rows = calculationRows(checked);
        assertThat(rows).hasSize(8).allSatisfy(row -> assertThat(row).containsEntry("exact", true));
        List<String> stepTitles = events.subList(0, events.size() - 1).stream()
                .map(TraceEvent::title)
                .toList();
        assertThat(stepTitles)
                .anyMatch(title ->
                        title.matches("B (update fails with SQLSTATE 40001|commit fails with SQLSTATE 40001)"));
        assertThat(stepTitles.getLast()).isEqualTo("B rolls back");
        for (TraceEvent event : events.subList(0, events.size() - 1)) {
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.methodName()).isEqualTo("writeSkewSerializable");
            assertThat(event.data()).containsOnlyKeys("isolationStep");
        }
        assertNoRowsLeft();
    }

    @Test
    void allExperimentsLeaveNoLabIsoAccountRowsBehind() throws Exception {
        for (String experiment : List.of(
                "dirty-read",
                "non-repeatable-read-committed",
                "non-repeatable-read-repeatable",
                "phantom-read-committed",
                "phantom-read-repeatable",
                "lost-update-committed",
                "lost-update-repeatable",
                "write-skew-repeatable",
                "write-skew-serializable")) {
            mvc.perform(experiment(experiment, session())).andExpect(status().isOk());
        }
        assertNoRowsLeft();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "dirty-write")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/transaction-isolation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("transaction-isolation"))
                .andExpect(jsonPath("$.title").value("Transaction Isolation Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(9))
                .andExpect(jsonPath("$.scenarios[0].id").value("dirty-read"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("READ UNCOMMITTED still reads 100 because PostgreSQL uses READ COMMITTED"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[1].id").value("non-repeatable-read-committed"))
                .andExpect(jsonPath("$.scenarios[2].id").value("non-repeatable-read-repeatable"))
                .andExpect(jsonPath("$.scenarios[3].id").value("phantom-read-committed"))
                .andExpect(jsonPath("$.scenarios[4].id").value("phantom-read-repeatable"))
                .andExpect(jsonPath("$.scenarios[5].id").value("lost-update-committed"))
                .andExpect(jsonPath("$.scenarios[6].id").value("lost-update-repeatable"))
                .andExpect(jsonPath("$.scenarios[6].title")
                        .value("REPEATABLE READ aborts B with SQLSTATE 40001 and keeps 110"))
                .andExpect(jsonPath("$.scenarios[6].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[7].id").value("write-skew-repeatable"))
                .andExpect(jsonPath("$.scenarios[8].id").value("write-skew-serializable"))
                .andExpect(jsonPath("$.scenarios[8].title")
                        .value("SERIALIZABLE aborts B with SQLSTATE 40001 and keeps one doctor on call"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/transaction-isolation").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Transaction İzolasyonu Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("READ UNCOMMITTED PostgreSQL READ COMMITTED kullandığı için yine 100 okur"))
                .andExpect(jsonPath("$.scenarios[6].title")
                        .value("REPEATABLE READ B bağlantısını SQLSTATE 40001 ile iptal eder ve 110 değerini korur"))
                .andExpect(
                        jsonPath("$.scenarios[8].title")
                                .value(
                                        "SERIALIZABLE B bağlantısını SQLSTATE 40001 ile iptal eder ve bir doktoru nöbette tutar"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[4].id").value("tx-isolation"))
                .andExpect(jsonPath("$.groups[9].modules[4].title").value("Transaction Isolation"))
                .andExpect(jsonPath("$.groups[9].modules[4].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[4].laboratoryIds[0]").value("transaction-isolation"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[4].title").value("Transaction İzolasyonu"));
    }

    /** Asserts the OBSERVED step notes and the final checked note, and returns the events. */
    private List<TraceEvent> assertNotes(
            String session, String methodName, String slug, List<String> stepTitles, int expectedFacts) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(stepTitles.size() + 1);
        for (int i = 0; i < stepTitles.size(); i++) {
            TraceEvent step = events.get(i);
            assertThat(step.eventType()).isEqualTo(EventType.NOTE);
            assertThat(step.layer()).isEqualTo(Layer.SERVICE);
            assertThat(step.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(step.className()).isEqualTo(SERVICE_CLASS);
            assertThat(step.methodName()).isEqualTo(methodName);
            assertThat(step.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(step.title()).isEqualTo(stepTitles.get(i));
            assertThat(step.explanation()).isNotBlank();
            assertThat(step.data()).containsOnlyKeys("isolationStep");
        }
        TraceEvent checked = events.getLast();
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " isolation facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        return events;
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_iso_account", Long.class))
                .isZero();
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
        return "iso-" + UUID.randomUUID().toString().replace("-", "");
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("isolationStep") || e.data().containsKey("calculations")))
                .toList();
    }

    private long sqlEventCount(String session) {
        String traceId = traceStore.summaries(session, 10).getFirst().traceId();
        return traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
