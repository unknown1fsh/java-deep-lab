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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.database.pessimistic.service.impl.PessimisticLockingLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * LK-02 (#128): the pessimistic locking lab runs all five experiments on PostgreSQL with a raw JDBC lock holder A and
 * a JPA contender B on one thread, checks every calculation against PostgreSQL row lock behaviour and Hibernate's
 * generated lock clauses, captures the SQL from the trace events and leaves no {@code lab_lk_job} row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class PessimisticLockingLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/pessimistic-locking/";
    private static final String LAB_ID = "pessimistic-locking";
    private static final String SERVICE_CLASS = PessimisticLockingLabServiceImpl.class.getName();
    private static final String LOCK_EXCEPTION = "PessimisticLockException";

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
    @Timeout(30)
    void lockTimeoutWaitsAndFailsWith55P03() throws Exception {
        String session = session();
        mvc.perform(experiment("lock-timeout", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("lock-timeout"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE"))
                .andExpect(row(1, "B SQL contains nowait", "Boolean", "false", "false"))
                .andExpect(row(2, "B SQL contains skip locked", "Boolean", "false", "false"))
                .andExpect(row(3, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(4, "SQLSTATE", "String", "55P03", "55P03"))
                .andExpect(row(5, "B waited >= 150 ms", "Boolean", "true", "true"))
                .andExpect(row(6, "jobs B got", "String", "none", "none"))
                .andExpect(row(7, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "lockTimeout", 2, 8);
        assertStepTitles(
                events,
                "A locks job-1 with FOR UPDATE",
                "B tries PESSIMISTIC_WRITE on job-1 with lock_timeout 200ms and fails with " + LOCK_EXCEPTION
                        + " (SQLSTATE 55P03)");
        TraceEvent failed = events.get(1);
        assertThat(failed.data())
                .containsKeys("pessimisticStep", "sql", "exception", "sqlState", "waitedAtLeast150Ms")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("exception", LOCK_EXCEPTION)
                .containsEntry("sqlState", "55P03")
                .containsEntry("waitedAtLeast150Ms", true);
        String sql = normalize((String) failed.data().get("sql"));
        assertThat(sql).contains("lab_lk_job").contains("for no key update");
        assertThat(sql).doesNotContain("nowait").doesNotContain("skip locked");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void nowaitFailsImmediatelyWithNowaitSql() throws Exception {
        String session = session();
        mvc.perform(experiment("nowait", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("nowait"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE"))
                .andExpect(row(1, "B SQL contains nowait", "Boolean", "true", "true"))
                .andExpect(row(2, "B SQL contains skip locked", "Boolean", "false", "false"))
                .andExpect(row(3, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(4, "SQLSTATE", "String", "55P03", "55P03"))
                .andExpect(row(5, "jobs B got", "String", "none", "none"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "nowait", 2, 7);
        assertStepTitles(
                events,
                "A locks job-1 with FOR UPDATE",
                "B tries PESSIMISTIC_WRITE on job-1 with NOWAIT and fails with " + LOCK_EXCEPTION
                        + " (SQLSTATE 55P03)");
        TraceEvent failed = events.get(1);
        assertThat(failed.data())
                .containsKeys("pessimisticStep", "sql", "exception", "sqlState")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("exception", LOCK_EXCEPTION)
                .containsEntry("sqlState", "55P03");
        String sql = normalize((String) failed.data().get("sql"));
        assertThat(sql).contains("lab_lk_job").contains("for no key update").contains("nowait");
        assertThat(sql).doesNotContain("skip locked");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void skipLockedReturnsJob3Job4AndJob5() throws Exception {
        String session = session();
        mvc.perform(experiment("skip-locked", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("skip-locked"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE"))
                .andExpect(row(1, "B SQL contains nowait", "Boolean", "false", "false"))
                .andExpect(row(2, "B SQL contains skip locked", "Boolean", "true", "true"))
                .andExpect(row(3, "B exception", "String", "none", "none"))
                .andExpect(row(4, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(5, "jobs B got", "String", "job-3,job-4,job-5", "job-3,job-4,job-5"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "skipLocked", 2, 7);
        assertStepTitles(
                events,
                "A locks job-1 and job-2 with FOR UPDATE",
                "B queries up to 3 jobs with PESSIMISTIC_WRITE SKIP LOCKED and gets job-3,job-4,job-5");
        TraceEvent succeeded = events.get(1);
        assertThat(succeeded.data())
                .containsKeys("pessimisticStep", "sql", "jobs")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("jobs", "job-3,job-4,job-5");
        String sql = normalize((String) succeeded.data().get("sql"));
        assertThat(sql).contains("lab_lk_job").contains("for no key update").contains("skip locked");
        assertThat(sql).doesNotContain("nowait");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void sharedReadLetsTheReaderThroughAndRejectsTheWriter() throws Exception {
        String session = session();
        mvc.perform(experiment("shared-read", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("shared-read"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(
                        0,
                        "B lock mode",
                        "String",
                        "PESSIMISTIC_READ,PESSIMISTIC_WRITE",
                        "PESSIMISTIC_READ,PESSIMISTIC_WRITE"))
                .andExpect(row(1, "B SQL contains nowait", "Boolean", "true", "true"))
                .andExpect(row(2, "B SQL contains skip locked", "Boolean", "false", "false"))
                .andExpect(row(3, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(4, "SQLSTATE", "String", "55P03", "55P03"))
                .andExpect(row(5, "jobs B got", "String", "job-1", "job-1"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "sharedRead", 3, 7);
        assertStepTitles(
                events,
                "A locks job-1 with FOR SHARE",
                "B locks job-1 with PESSIMISTIC_READ NOWAIT and gets job-1",
                "B tries PESSIMISTIC_WRITE on job-1 with NOWAIT and fails with " + LOCK_EXCEPTION
                        + " (SQLSTATE 55P03)");
        TraceEvent read = events.get(1);
        assertThat(read.data())
                .containsKeys("pessimisticStep", "sql", "jobs")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("jobs", "job-1");
        assertThat(normalize((String) read.data().get("sql")))
                .contains("lab_lk_job")
                .contains("for share")
                .contains("nowait");
        TraceEvent write = events.get(2);
        assertThat(write.data())
                .containsKeys("pessimisticStep", "sql", "exception", "sqlState")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("exception", LOCK_EXCEPTION)
                .containsEntry("sqlState", "55P03");
        assertThat(normalize((String) write.data().get("sql")))
                .contains("lab_lk_job")
                .contains("for no key update")
                .contains("nowait");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void afterCommitReleasesTheLockForB() throws Exception {
        String session = session();
        mvc.perform(experiment("after-commit", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("after-commit"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE"))
                .andExpect(row(1, "B SQL contains nowait", "Boolean", "true", "true"))
                .andExpect(row(2, "B SQL contains skip locked", "Boolean", "false", "false"))
                .andExpect(row(3, "B exception", "String", "none", "none"))
                .andExpect(row(4, "SQLSTATE", "String", "none", "none"))
                .andExpect(row(5, "jobs B got", "String", "job-1", "job-1"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "afterCommit", 3, 7);
        assertStepTitles(
                events,
                "A locks job-1 with FOR UPDATE",
                "A commits",
                "B locks job-1 with PESSIMISTIC_WRITE NOWAIT and gets job-1");
        TraceEvent read = events.get(2);
        assertThat(read.data())
                .containsKeys("pessimisticStep", "sql", "jobs")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("jobs", "job-1");
        assertThat(normalize((String) read.data().get("sql")))
                .contains("lab_lk_job")
                .contains("for no key update")
                .contains("nowait");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void allExperimentsLeaveNoLabLkJobRowsBehind() throws Exception {
        for (String experiment : List.of("lock-timeout", "nowait", "skip-locked", "shared-read", "after-commit")) {
            mvc.perform(experiment(experiment, session())).andExpect(status().isOk());
        }
        assertNoRowsLeft();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "optimistic")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/pessimistic-locking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("pessimistic-locking"))
                .andExpect(jsonPath("$.title").value("Pessimistic Locking Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(5))
                .andExpect(jsonPath("$.scenarios[0].id").value("lock-timeout"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("A waiting FOR UPDATE fails with SQLSTATE 55P03 after the 200 ms lock timeout"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[1].id").value("nowait"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("NOWAIT makes B fail immediately with SQLSTATE 55P03 instead of waiting"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("skip-locked"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("SKIP LOCKED lets B take job-3, job-4 and job-5 while A holds job-1 and job-2"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[3].id").value("shared-read"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("FOR SHARE is compatible with FOR SHARE but blocks a PESSIMISTIC_WRITE writer"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[4].id").value("after-commit"))
                .andExpect(jsonPath("$.scenarios[4].title")
                        .value("A commit releases the lock so B's PESSIMISTIC_WRITE NOWAIT succeeds"))
                .andExpect(jsonPath("$.scenarios[4].kind").value("HAPPY"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/pessimistic-locking").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Pessimistic Locking Labı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Bekleyen FOR UPDATE, 200 ms lock_timeout sonrası SQLSTATE 55P03 ile başarısız olur"))
                .andExpect(
                        jsonPath("$.scenarios[2].title")
                                .value(
                                        "SKIP LOCKED, A job-1 ve job-2 satırlarını tutarken B değerine job-3, job-4 ve job-5 satırlarını almasını sağlar"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[7].id").value("lk-pessimistic"))
                .andExpect(jsonPath("$.groups[9].modules[7].title").value("Pessimistic Locking"))
                .andExpect(jsonPath("$.groups[9].modules[7].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[7].laboratoryIds[0]").value("pessimistic-locking"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[7].title").value("Pessimistic Locking"))
                .andExpect(
                        jsonPath("$.groups[9].modules[7].description")
                                .value(
                                        "Pessimistic locking: PostgreSQL üzerinde SELECT ... FOR UPDATE ve FOR SHARE satır kilitleri, SQLSTATE 55P03 ile lock_timeout, NOWAIT, SKIP LOCKED ve commit sonrası kilidin serbest bırakılması"));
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
            assertThat(step.data()).containsKey("pessimisticStep");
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
                .containsOnlyKeys("pessimisticStep", "rowsLeftAfterCleanup")
                .containsEntry("pessimisticStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);

        TraceEvent checked = events.get(expectedSteps + 1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo(
                        "Checked " + expectedFacts + " pessimistic locking facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        return events;
    }

    private static void assertStepTitles(List<TraceEvent> events, String... expectedTitles) {
        assertThat(events.subList(0, expectedTitles.length))
                .extracting(TraceEvent::title)
                .containsExactly(expectedTitles);
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_lk_job", Long.class))
                .isZero();
    }

    private static String normalize(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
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
        return "pessimistic-" + UUID.randomUUID().toString().replace("-", "");
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("pessimisticStep") || e.data().containsKey("calculations")))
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
