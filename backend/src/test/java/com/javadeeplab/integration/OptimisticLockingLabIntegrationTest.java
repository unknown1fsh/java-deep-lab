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
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.database.optimistic.service.impl.OptimisticLockingLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * LK-01 (#126): the optimistic locking lab runs all four experiments on PostgreSQL, checks every calculation against
 * the documented behaviour of a version column and leaves no {@code lab_lk_stock} row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class OptimisticLockingLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/optimistic-locking/";
    private static final String LAB_ID = "optimistic-locking";
    private static final String SERVICE_CLASS = OptimisticLockingLabServiceImpl.class.getName();
    private static final String LOCK_EXCEPTION = "OptimisticLockException";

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
    void withoutVersionLosesTheUpdate() throws Exception {
        String session = session();
        mvc.perform(experiment("without-version", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("without-version"))
                .andExpect(jsonPath("$.calculations.length()").value(12))
                .andExpect(row(0, "A read stock", "Integer", "10", "10"))
                .andExpect(row(1, "A read version", "Integer", "0", "0"))
                .andExpect(row(2, "B read stock", "Integer", "10", "10"))
                .andExpect(row(3, "B read version", "Integer", "0", "0"))
                .andExpect(row(4, "A written stock", "Integer", "7", "7"))
                .andExpect(row(5, "A written version", "Integer", "0", "0"))
                .andExpect(row(6, "B exception", "String", "none", "none"))
                .andExpect(row(7, "B attempts", "Integer", "1", "1"))
                .andExpect(row(8, "final stock", "Integer", "6", "6"))
                .andExpect(row(9, "final version", "Integer", "0", "0"))
                .andExpect(row(10, "lost update", "Boolean", "true", "true"))
                .andExpect(row(11, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "withoutVersion", 5, 12);
        assertStepTitles(
                events,
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A writes stock 7 version 0 and commits",
                "B writes stale stock 6 version 0 and commits",
                "Fresh query after all writes: stock 6 version 0");
        assertThat(stepActors(events, 5)).containsExactly("A", "B", "A", "B", "final");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void withVersionRejectsTheStaleWrite() throws Exception {
        String session = session();
        mvc.perform(experiment("with-version", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("with-version"))
                .andExpect(jsonPath("$.calculations.length()").value(12))
                .andExpect(row(0, "A read stock", "Integer", "10", "10"))
                .andExpect(row(1, "A read version", "Integer", "0", "0"))
                .andExpect(row(2, "B read stock", "Integer", "10", "10"))
                .andExpect(row(3, "B read version", "Integer", "0", "0"))
                .andExpect(row(4, "A written stock", "Integer", "7", "7"))
                .andExpect(row(5, "A written version", "Integer", "1", "1"))
                .andExpect(row(6, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(7, "B attempts", "Integer", "1", "1"))
                .andExpect(row(8, "final stock", "Integer", "7", "7"))
                .andExpect(row(9, "final version", "Integer", "1", "1"))
                .andExpect(row(10, "lost update", "Boolean", "false", "false"))
                .andExpect(row(11, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "withVersion", 5, 12);
        assertStepTitles(
                events,
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A writes stock 7 version 1 and commits",
                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                "Fresh query after all writes: stock 7 version 1");
        assertThat(stepActors(events, 5)).containsExactly("A", "B", "A", "B", "final");
        assertThat(events.get(3).data()).containsOnlyKeys("lockingStep").containsEntry("lockingStep", "B");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void retryReReadsAndCommitsStock3Version2() throws Exception {
        String session = session();
        mvc.perform(experiment("retry", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("retry"))
                .andExpect(jsonPath("$.calculations.length()").value(14))
                .andExpect(row(0, "A read stock", "Integer", "10", "10"))
                .andExpect(row(1, "A read version", "Integer", "0", "0"))
                .andExpect(row(2, "B read stock", "Integer", "10", "10"))
                .andExpect(row(3, "B read version", "Integer", "0", "0"))
                .andExpect(row(4, "A written stock", "Integer", "7", "7"))
                .andExpect(row(5, "A written version", "Integer", "1", "1"))
                .andExpect(row(6, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(7, "B attempts", "Integer", "2", "2"))
                .andExpect(row(8, "B re-read stock", "Integer", "7", "7"))
                .andExpect(row(9, "B re-read version", "Integer", "1", "1"))
                .andExpect(row(10, "final stock", "Integer", "3", "3"))
                .andExpect(row(11, "final version", "Integer", "2", "2"))
                .andExpect(row(12, "lost update", "Boolean", "false", "false"))
                .andExpect(row(13, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "retry", 7, 14);
        assertStepTitles(
                events,
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A writes stock 7 version 1 and commits",
                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                "B re-reads stock 7 version 1",
                "B writes stock 3 version 2 and commits",
                "Fresh query after all writes: stock 3 version 2");
        assertThat(stepActors(events, 7)).containsExactly("A", "B", "A", "B", "B", "B", "final");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void versionSqlCapturesTheVersionPredicateAndZeroAffectedRows() throws Exception {
        String session = session();
        mvc.perform(experiment("version-sql", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("version-sql"))
                .andExpect(jsonPath("$.calculations.length()").value(14))
                .andExpect(row(0, "A read stock", "Integer", "10", "10"))
                .andExpect(row(1, "A read version", "Integer", "0", "0"))
                .andExpect(row(2, "B read stock", "Integer", "10", "10"))
                .andExpect(row(3, "B read version", "Integer", "0", "0"))
                .andExpect(row(4, "A written stock", "Integer", "7", "7"))
                .andExpect(row(5, "A written version", "Integer", "1", "1"))
                .andExpect(row(6, "B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION))
                .andExpect(row(7, "B attempts", "Integer", "1", "1"))
                .andExpect(row(8, "rows updated by B", "Integer", "0", "0"))
                .andExpect(row(9, "B update uses version predicate", "Boolean", "true", "true"))
                .andExpect(row(10, "final stock", "Integer", "7", "7"))
                .andExpect(row(11, "final version", "Integer", "1", "1"))
                .andExpect(row(12, "lost update", "Boolean", "false", "false"))
                .andExpect(row(13, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "versionSql", 5, 14);
        assertStepTitles(
                events,
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A writes stock 7 version 1 and commits",
                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                "Fresh query after all writes: stock 7 version 1");
        TraceEvent failed = events.get(3);
        assertThat(failed.data())
                .containsOnlyKeys("lockingStep", "versionPredicate", "sql", "rowsUpdated")
                .containsEntry("lockingStep", "B")
                .containsEntry("versionPredicate", true)
                .containsEntry("rowsUpdated", 0);
        String sql = (String) failed.data().get("sql");
        assertThat(sql).isNotBlank();
        String normalized = sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
        assertThat(normalized).contains("update lab_lk_stock");
        assertThat(normalized).containsPattern("\\bversion\\s*=\\s*\\?");
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    void allExperimentsLeaveNoLabLkStockRowsBehind() throws Exception {
        for (String experiment : List.of("without-version", "with-version", "retry", "version-sql")) {
            mvc.perform(experiment(experiment, session())).andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_lk_stock", Long.class))
                .isZero();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "pessimistic")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/optimistic-locking"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("optimistic-locking"))
                .andExpect(jsonPath("$.title").value("Optimistic Locking Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(4))
                .andExpect(jsonPath("$.scenarios[0].id").value("without-version"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Without @Version B overwrites A and the update is lost"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("with-version"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("@Version rejects B's stale update and keeps A's stock 7"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("retry"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("B re-reads after the conflict and applies both changes"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[3].id").value("version-sql"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("The failed UPDATE contains version=? and affects 0 rows"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("COMPARE"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/optimistic-locking").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Optimistic Locking Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("@Version olmadan B, A değerinin üzerine yazar ve güncelleme kaybolur"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("@Version, B bayat güncellemesini reddeder ve A stock 7 değerini korur"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("Başarısız UPDATE version=? içerir ve 0 satırı etkiler"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[6].id").value("lk-optimistic"))
                .andExpect(jsonPath("$.groups[9].modules[6].title").value("Optimistic Locking"))
                .andExpect(jsonPath("$.groups[9].modules[6].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[6].laboratoryIds[0]").value("optimistic-locking"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[6].title").value("Optimistic Locking"));
    }

    private List<TraceEvent> assertExperimentNotes(
            String session, String methodName, int expectedSteps, int expectedFacts) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(expectedSteps + 1);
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
            assertThat(step.data()).containsKey("lockingStep");
        }
        TraceEvent checked = events.get(expectedSteps);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo(
                        "Checked " + expectedFacts + " optimistic locking facts; 0 differ from the observed results");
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

    private static List<Object> stepActors(List<TraceEvent> events, int expectedSteps) {
        return events.subList(0, expectedSteps).stream()
                .map(event -> event.data().get("lockingStep"))
                .toList();
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_lk_stock", Long.class))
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
        return "optimistic-" + UUID.randomUUID().toString().replace("-", "");
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("lockingStep") || e.data().containsKey("calculations")))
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
