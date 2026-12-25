package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.anyOf;
import static org.hamcrest.Matchers.is;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import com.javadeeplab.database.deadlock.service.impl.DeadlockLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * DB-01 (#134): the deadlock lab produces a real PostgreSQL deadlock with two transactional JDBC connections A and B
 * on worker threads plus an auto-commit observer polling pg_locks, checks every calculation against PostgreSQL locking
 * behaviour and the real final balances, captures the SQL from the trace events, leaves no {@code lab_dl_account} row
 * behind and finishes every request within 10 s. The deadlock experiment is run three times to show it is not flaky.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class DeadlockLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/deadlock/";
    private static final String LAB_ID = "deadlock";
    private static final String SERVICE_CLASS = DeadlockLabServiceImpl.class.getName();
    private static final List<String> SLUGS = List.of("deadlock", "consistent-order", "blocking-view");
    private static final long MAX_REQUEST_MILLIS = 10_000;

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
    @Timeout(60)
    void deadlockAbortsExactlyOneSideThreeTimesInARow() throws Exception {
        for (int run = 0; run < 3; run++) {
            String session = session();
            performWithinLimit(experiment("deadlock", session))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.experiment").value("deadlock"))
                    .andExpect(jsonPath("$.calculations.length()").value(6))
                    .andExpect(row(0, "deadlocks detected (40P01)", "Integer", "1", "1"))
                    .andExpect(row(1, "transactions committed", "Integer", "1", "1"))
                    .andExpect(row(2, "transactions rolled back", "Integer", "1", "1"))
                    .andExpect(jsonPath("$.calculations[3].expression").value("victim"))
                    .andExpect(jsonPath("$.calculations[3].type").value("String"))
                    .andExpect(jsonPath("$.calculations[3].value").value(anyOf(is("A"), is("B"))))
                    .andExpect(jsonPath("$.calculations[3].expected").value("A or B"))
                    .andExpect(jsonPath("$.calculations[3].exact").value(true))
                    .andExpect(row(4, "final balance sum", "Integer", "180", "180"))
                    .andExpect(row(5, "rows left after cleanup", "Integer", "0", "0"));

            List<TraceEvent> events = assertExperimentNotes(session, "deadlock", 5, 6);
            TraceEvent victimStep = events.get(4);
            assertThat(victimStep.title())
                    .startsWith("PostgreSQL aborts ")
                    .contains("SQLSTATE 40P01")
                    .endsWith(" commits");
            assertThat(victimStep.data())
                    .containsKeys("deadlockStep", "pidA", "pidB", "victim", "survivor", "sqlState", "sql")
                    .containsEntry("sqlState", "40P01")
                    .containsEntry("deadlocksDetected", 1)
                    .containsEntry("committed", 1)
                    .containsEntry("rolledBack", 1);
            assertThat(victimStep.data().get("victim")).isIn("A", "B");
            assertThat(victimStep.data().get("victim"))
                    .isNotEqualTo(victimStep.data().get("survivor"));
            int pidA = (Integer) events.get(0).data().get("pid");
            int pidB = (Integer) events.get(1).data().get("pid");
            assertThat(pidA).isNotEqualTo(pidB);
            assertThat(victimStep.data()).containsEntry("pidA", pidA).containsEntry("pidB", pidB);
            assertThat(waitingLocks(events.get(2))).isNotEmpty().allSatisfy(lock -> {
                assertThat(lock).containsEntry("granted", false);
                assertThat(lock.get("locktype")).isNotNull();
                assertThat(lock.get("mode")).isNotNull();
            });
            assertThat(waitingLocks(events.get(3))).isNotEmpty();
            assertThat(normalize((String) events.get(2).data().get("sql")))
                    .contains("update lab_dl_account set balance");
            assertThat(normalize((String) victimStep.data().get("sql"))).contains("update lab_dl_account set balance");
            assertThat(blockingPids(events.get(3))).contains(pidA);
            assertThat(sqlEventCount(session)).isPositive();
            assertAllCalculationsExact(session, 1);
            assertNoRowsLeft();
        }
    }

    @Test
    @Timeout(30)
    void consistentOrderWaitsWithoutDeadlockAndBothCommit() throws Exception {
        String session = session();
        performWithinLimit(experiment("consistent-order", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("consistent-order"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "deadlocks detected (40P01)", "Integer", "0", "0"))
                .andExpect(row(1, "transactions committed", "Integer", "2", "2"))
                .andExpect(row(2, "B waited for A", "Boolean", "true", "true"))
                .andExpect(row(3, "final balance sum", "Integer", "160", "160"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "consistentOrder", 4, 5);
        int pidA = (Integer) events.get(0).data().get("pid");
        int pidB = (Integer) events.get(1).data().get("pid");
        assertThat(pidA).isNotEqualTo(pidB);
        assertThat(events.get(1).data())
                .containsEntry("pid", pidB)
                .containsEntry("waited", true)
                .containsKeys("waitingLocks", "blockingPids");
        assertThat(waitingLocks(events.get(1))).isNotEmpty();
        assertThat(blockingPids(events.get(1))).contains(pidA);
        assertThat(normalize((String) events.get(1).data().get("sql"))).contains("update lab_dl_account set balance");
        assertThat(normalize((String) events.get(2).data().get("sql"))).contains("update lab_dl_account set balance");
        assertThat(normalize((String) events.get(3).data().get("sql"))).contains("update lab_dl_account set balance");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void blockingViewShowsTheWaitingLockAndTheBlockerPid() throws Exception {
        String session = session();
        performWithinLimit(experiment("blocking-view", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("blocking-view"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "B waiting locks (granted = false)", "Integer", "1", "1"))
                .andExpect(row(1, "B waiting lock type", "String", "transactionid", "transactionid"))
                .andExpect(row(2, "pg_blocking_pids(B) contains A pid", "Boolean", "true", "true"))
                .andExpect(row(3, "final balance sum", "Integer", "200", "200"))
                .andExpect(row(4, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "blockingView", 4, 5);
        int pidA = (Integer) events.get(0).data().get("pid");
        int pidB = (Integer) events.get(1).data().get("pid");
        assertThat(pidA).isNotEqualTo(pidB);
        assertThat(events.get(0).data()).containsEntry("pid", pidA);
        assertThat(events.get(1).data()).containsEntry("pid", pidB).containsEntry("waited", true);
        TraceEvent observerStep = events.get(2);
        assertThat(observerStep.title()).contains("pg_locks").contains("pg_blocking_pids");
        assertThat(observerStep.data())
                .containsEntry("deadlockStep", "observer")
                .containsEntry("pidA", pidA)
                .containsEntry("pidB", pidB)
                .containsEntry("blockingPids", List.of(pidA));
        List<Map<String, Object>> locks = waitingLocks(observerStep);
        assertThat(locks).hasSize(1);
        assertThat(locks.getFirst())
                .containsEntry("locktype", "transactionid")
                .containsEntry("mode", "ShareLock")
                .containsEntry("granted", false);
        assertThat(events.get(3).title()).contains("rolls back").contains("nothing changes");
        assertThat(normalize((String) events.get(1).data().get("sql"))).contains("update lab_dl_account set balance");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(60)
    void everyExperimentLeavesNoLabDlAccountRowsBehind() throws Exception {
        for (String slug : SLUGS) {
            performWithinLimit(experiment(slug, session())).andExpect(status().isOk());
        }
        assertNoRowsLeft();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "dead-lock")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/deadlock"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("deadlock"))
                .andExpect(jsonPath("$.title").value("Deadlock Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(3))
                .andExpect(jsonPath("$.scenarios[0].id").value("deadlock"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Opposite lock order deadlocks: one transaction is aborted with SQLSTATE 40P01"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("consistent-order"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("Same lock order waits instead of deadlocking and both transactions commit"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("blocking-view"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("COMPARE"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/deadlock").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Deadlock Labı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Zıt kilit sırası deadlock oluşturur: bir transaction SQLSTATE 40P01 ile iptal edilir"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("Aynı kilit sırası deadlock yerine bekler ve iki transaction da commit eder"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[9].id").value("db-deadlock"))
                .andExpect(jsonPath("$.groups[9].modules[9].title").value("Deadlock"))
                .andExpect(jsonPath("$.groups[9].modules[9].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[9].laboratoryIds[0]").value("deadlock"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[9].title").value("Deadlock"))
                .andExpect(
                        jsonPath("$.groups[9].modules[9].description")
                                .value(
                                        "Deadlock: zıt kilit sırasıyla gerçek PostgreSQL deadlock ve SQLSTATE 40P01, tutarlı kilit sırası çözümü ve pg_locks ile pg_blocking_pids üzerinden kilit beklemesi incelemesi"));
    }

    private ResultActions performWithinLimit(RequestBuilder request) throws Exception {
        long started = System.nanoTime();
        ResultActions actions = mvc.perform(request);
        actions.andReturn();
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;
        assertThat(elapsedMillis).isLessThan(MAX_REQUEST_MILLIS);
        return actions;
    }

    private List<TraceEvent> assertExperimentNotes(
            String session, String methodName, int expectedSteps, int expectedFacts) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(expectedSteps + 2);
        for (int i = 0; i < expectedSteps; i++) {
            TraceEvent step = events.get(i);
            assertThat(step.eventType()).isEqualTo(EventType.NOTE);
            assertThat(step.layer()).isEqualTo(Layer.SERVICE);
            assertThat(step.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(step.className()).isEqualTo(SERVICE_CLASS);
            assertThat(step.methodName()).isEqualTo(methodName);
            assertThat(step.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(step.title()).isNotBlank();
            assertThat(step.explanation()).isNotBlank();
            assertThat(step.data()).containsKey("deadlockStep");
        }
        TraceEvent cleanup = events.get(expectedSteps);
        assertThat(cleanup.eventType()).isEqualTo(EventType.NOTE);
        assertThat(cleanup.layer()).isEqualTo(Layer.SERVICE);
        assertThat(cleanup.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(cleanup.className()).isEqualTo(SERVICE_CLASS);
        assertThat(cleanup.methodName()).isEqualTo(methodName);
        assertThat(cleanup.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(cleanup.title()).isEqualTo("Cleanup deleted this run id rows: 0 rows left");
        assertThat(cleanup.data())
                .containsOnlyKeys("deadlockStep", "rowsLeftAfterCleanup")
                .containsEntry("deadlockStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);

        TraceEvent checked = events.get(expectedSteps + 1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " deadlock facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts);
        return events;
    }

    /** Only the lab's own events: its step notes and the checked notes, whose data carries the calculations. */
    private List<TraceEvent> checkedEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
    }

    private void assertAllCalculationsExact(String session, int expectedCheckedEvents) {
        List<TraceEvent> checked = checkedEvents(session);
        assertThat(checked).hasSize(expectedCheckedEvents);
        for (TraceEvent event : checked) {
            assertThat(calculationRows(event)).isNotEmpty().allSatisfy(row -> {
                assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
                assertThat(row).containsEntry("exact", true);
                if ("victim".equals(row.get("expression"))) {
                    // Informational row: PostgreSQL picks either side, so A or B is exact while expected is "A or B".
                    assertThat(row.get("expected")).isEqualTo("A or B");
                    assertThat(row.get("value")).isIn("A", "B");
                } else {
                    assertThat(row.get("value")).isEqualTo(row.get("expected"));
                }
            });
        }
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_dl_account", Long.class))
                .isZero();
    }

    private static String normalize(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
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
        return "deadlock-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("deadlockStep") || e.data().containsKey("calculations")))
                .toList();
    }

    private long sqlEventCount(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> waitingLocks(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("waitingLocks");
    }

    @SuppressWarnings("unchecked")
    private static List<Integer> blockingPids(TraceEvent event) {
        return (List<Integer>) event.data().get("blockingPids");
    }
}
