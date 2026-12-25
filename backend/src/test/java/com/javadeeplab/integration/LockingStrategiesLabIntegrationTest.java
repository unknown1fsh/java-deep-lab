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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;

import com.javadeeplab.database.strategies.service.impl.LockingStrategiesLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * LK-03 (#132): the locking strategies lab runs the same lost-update race on PostgreSQL under eight locking strategies
 * with two JDBC connections on one thread, checks every calculation against PostgreSQL locking behaviour and the real
 * final row, captures the SQL from the trace events, leaves no {@code lab_lk_stock} row behind and compares all eight
 * strategies through the {@code compare} scenario.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class LockingStrategiesLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/locking-strategies/";
    private static final String LAB_ID = "locking-strategies";
    private static final String SERVICE_CLASS = LockingStrategiesLabServiceImpl.class.getName();
    private static final List<String> SLUGS = List.of(
            "no-lock",
            "atomic-update",
            "optimistic-version",
            "optimistic-retry",
            "pessimistic-nowait",
            "repeatable-read",
            "serializable",
            "advisory-lock",
            "compare");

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
    void noLockLosesTheUpdate() throws Exception {
        String session = session();
        mvc.perform(experiment("no-lock", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("no-lock"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "6", "6"))
                .andExpect(row(1, "B outcome", "String", "committed", "committed"))
                .andExpect(row(2, "B SQLSTATE", "String", "none", "none"))
                .andExpect(row(3, "lost update", "Boolean", "true", "true"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "1", "1"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "noLock", 4, 7);
        assertStepTitles(
                subList(events, 4),
                "A reads stock 10",
                "B reads stock 10",
                "A writes stock 7 and commits",
                "B writes stock 6 and commits");
        assertThat(events.get(0).data())
                .containsKeys("lockingStrategiesStep", "sql", "stock")
                .containsEntry("lockingStrategiesStep", "A")
                .containsEntry("stock", 10);
        assertThat(normalize((String) events.get(0).data().get("sql"))).contains("select stock from lab_lk_stock");
        assertThat(events.get(3).data())
                .containsKeys("lockingStrategiesStep", "sql", "stock", "rowsUpdated", "outcome")
                .containsEntry("lockingStrategiesStep", "B")
                .containsEntry("rowsUpdated", 1)
                .containsEntry("outcome", "committed");
        assertThat(normalize((String) events.get(3).data().get("sql"))).contains("update lab_lk_stock set stock");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void atomicUpdateAppliesBothTakes() throws Exception {
        String session = session();
        mvc.perform(experiment("atomic-update", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("atomic-update"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "3", "3"))
                .andExpect(row(1, "B outcome", "String", "committed", "committed"))
                .andExpect(row(2, "B SQLSTATE", "String", "none", "none"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "1", "1"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "atomicUpdate", 2, 7);
        assertStepTitles(
                subList(events, 2),
                "A runs UPDATE ... SET stock = stock - 3 and updates 1 rows, then commits",
                "B runs UPDATE ... SET stock = stock - 4 and updates 1 rows, then commits");
        String sql = normalize((String) events.get(1).data().get("sql"));
        assertThat(sql).contains("update lab_lk_stock set stock = stock -").contains("stock >= ?");
        assertThat(events.get(1).data()).containsEntry("rowsUpdated", 1).containsEntry("take", 4);
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void optimisticVersionRejectsTheStaleWrite() throws Exception {
        String session = session();
        mvc.perform(experiment("optimistic-version", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("optimistic-version"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "7", "7"))
                .andExpect(row(1, "B outcome", "String", "rejected", "rejected"))
                .andExpect(row(2, "B SQLSTATE", "String", "none", "none"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "0", "0"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "optimisticVersion", 4, 7);
        assertStepTitles(
                subList(events, 4),
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A runs UPDATE ... WHERE version = 0 with stock 7, updates 1 rows and commits",
                "B runs UPDATE ... WHERE version = 0 with stock 6, updates 0 rows; rejected and rolls back");
        String sql = normalize((String) events.get(3).data().get("sql"));
        assertThat(sql)
                .contains("update lab_lk_stock")
                .contains("version = version + 1")
                .contains("version = ?");
        assertThat(events.get(3).data()).containsEntry("rowsUpdated", 0).containsEntry("outcome", "rejected");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void optimisticRetryReReadsAndCommitsBothTakes() throws Exception {
        String session = session();
        mvc.perform(experiment("optimistic-retry", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("optimistic-retry"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "3", "3"))
                .andExpect(row(1, "B outcome", "String", "committed", "committed"))
                .andExpect(row(2, "B SQLSTATE", "String", "none", "none"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "1", "1"))
                .andExpect(row(5, "rows updated by B", "Integer", "1", "1"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "optimisticRetry", 6, 7);
        assertStepTitles(
                subList(events, 6),
                "A reads stock 10 version 0",
                "B reads stock 10 version 0",
                "A runs UPDATE ... WHERE version = 0 with stock 7, updates 1 rows and commits",
                "B runs UPDATE ... WHERE version = 0 with stock 6, updates 0 rows; rejected and rolls back",
                "B re-reads stock 7 version 1 after rolling back",
                "B retries with version 1 and stock 3, updates 1 rows and commits");
        assertThat(events.get(4).data()).containsEntry("stock", 7).containsEntry("version", 1L);
        assertThat(events.get(5).data())
                .containsEntry("rowsUpdated", 1)
                .containsEntry("stock", 3)
                .containsEntry("outcome", "committed")
                .containsEntry("retries", 1);
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void pessimisticNowaitFailsBWith55P03() throws Exception {
        String session = session();
        mvc.perform(experiment("pessimistic-nowait", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("pessimistic-nowait"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "7", "7"))
                .andExpect(row(1, "B outcome", "String", "rejected", "rejected"))
                .andExpect(row(2, "B SQLSTATE", "String", "55P03", "55P03"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "0", "0"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "pessimisticNowait", 3, 7);
        assertStepTitles(
                subList(events, 3),
                "A locks the row with SELECT ... FOR UPDATE and reads stock 10",
                "B runs SELECT ... FOR UPDATE NOWAIT and fails with SQLSTATE 55P03, then rolls back",
                "A writes stock 7 and commits");
        assertThat(normalize((String) events.get(0).data().get("sql")))
                .contains("select stock, version from lab_lk_stock")
                .contains("for update")
                .doesNotContain("nowait");
        String nowaitSql = normalize((String) events.get(1).data().get("sql"));
        assertThat(nowaitSql).contains("for update nowait");
        assertThat(events.get(1).data()).containsEntry("sqlState", "55P03").containsEntry("outcome", "rejected");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void repeatableReadAbortsBWith40001() throws Exception {
        assertSnapshotConflict("repeatable-read", "repeatableRead", "REPEATABLE READ");
    }

    @Test
    @Timeout(30)
    void serializableAbortsBWith40001() throws Exception {
        assertSnapshotConflict("serializable", "serializable", "SERIALIZABLE");
    }

    private void assertSnapshotConflict(String slug, String methodName, String isolation) throws Exception {
        String session = session();
        mvc.perform(experiment(slug, session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value(slug))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "7", "7"))
                .andExpect(row(1, "B outcome", "String", "rejected", "rejected"))
                .andExpect(row(2, "B SQLSTATE", "String", "40001", "40001"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "0", "0"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, methodName, 6, 7);
        assertStepTitles(
                subList(events, 6),
                "A starts a transaction at " + isolation,
                "B starts a transaction at " + isolation,
                "A reads stock 10",
                "B reads stock 10",
                "A writes stock 7 and commits",
                "B runs UPDATE and fails with SQLSTATE 40001, then rolls back");
        assertThat(events.get(5).data()).containsEntry("sqlState", "40001").containsEntry("outcome", "rejected");
        assertThat(normalize((String) events.get(5).data().get("sql"))).contains("update lab_lk_stock set stock");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(30)
    void advisoryLockTurnsBAwayAndKeepsStock7() throws Exception {
        String session = session();
        mvc.perform(experiment("advisory-lock", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("advisory-lock"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "final stock", "Integer", "7", "7"))
                .andExpect(row(1, "B outcome", "String", "rejected", "rejected"))
                .andExpect(row(2, "B SQLSTATE", "String", "none", "none"))
                .andExpect(row(3, "lost update", "Boolean", "false", "false"))
                .andExpect(row(4, "B retries", "Integer", "0", "0"))
                .andExpect(row(5, "rows updated by B", "Integer", "0", "0"))
                .andExpect(row(6, "rows left after cleanup", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "advisoryLock", 3, 7);
        assertStepTitles(
                subList(events, 3), events.get(0).title(), events.get(1).title(), "A writes stock 7 and commits");
        assertThat(events.get(0).title())
                .startsWith("A runs pg_try_advisory_xact_lock(")
                .endsWith("and gets true");
        assertThat(events.get(1).title())
                .startsWith("B runs pg_try_advisory_xact_lock(")
                .endsWith("and gets false, so B does not write and rolls back");
        assertThat(normalize((String) events.get(0).data().get("sql"))).contains("pg_try_advisory_xact_lock");
        assertThat(normalize((String) events.get(1).data().get("sql"))).contains("pg_try_advisory_xact_lock");
        assertThat(events.get(0).data()).containsEntry("acquired", true);
        assertThat(events.get(1).data()).containsEntry("acquired", false).containsEntry("outcome", "rejected");
        assertThat(sqlEventCount(session)).isPositive();
        assertAllCalculationsExact(session, 1);
        assertNoRowsLeft();
    }

    @Test
    @Timeout(60)
    void compareReturnsTwoExactRowsPerStrategy() throws Exception {
        String session = session();
        ResultActions actions = mvc.perform(experiment("compare", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("compare"))
                .andExpect(jsonPath("$.calculations.length()").value(16));
        String[][] expected = {
            {"no-lock final stock", "Integer", "6", "6"},
            {"no-lock B outcome", "String", "committed", "committed"},
            {"atomic-update final stock", "Integer", "3", "3"},
            {"atomic-update B outcome", "String", "committed", "committed"},
            {"optimistic-version final stock", "Integer", "7", "7"},
            {"optimistic-version B outcome", "String", "rejected", "rejected"},
            {"optimistic-retry final stock", "Integer", "3", "3"},
            {"optimistic-retry B outcome", "String", "committed", "committed"},
            {"pessimistic-nowait final stock", "Integer", "7", "7"},
            {"pessimistic-nowait B outcome", "String", "rejected", "rejected"},
            {"repeatable-read final stock", "Integer", "7", "7"},
            {"repeatable-read B outcome", "String", "rejected", "rejected"},
            {"serializable final stock", "Integer", "7", "7"},
            {"serializable B outcome", "String", "rejected", "rejected"},
            {"advisory-lock final stock", "Integer", "7", "7"},
            {"advisory-lock B outcome", "String", "rejected", "rejected"}
        };
        for (int i = 0; i < expected.length; i++) {
            actions.andExpect(row(i, expected[i][0], expected[i][1], expected[i][2], expected[i][3]));
        }

        List<TraceEvent> checked = checkedEvents(session);
        assertThat(checked).hasSize(9);
        assertAllCalculationRowsExact(checked);
        TraceEvent comparison = checked.getLast();
        assertThat(comparison.eventType()).isEqualTo(EventType.NOTE);
        assertThat(comparison.layer()).isEqualTo(Layer.SERVICE);
        assertThat(comparison.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(comparison.className()).isEqualTo(SERVICE_CLASS);
        assertThat(comparison.methodName()).isEqualTo("compare");
        assertThat(comparison.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(comparison.title())
                .isEqualTo("Checked 16 locking strategy facts; 0 differ from the observed results");
        assertThat(comparison.explanation()).isNotBlank();
        assertThat(comparison.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(comparison)).hasSize(16);
        assertThat(sqlEventCount(session)).isPositive();
        assertNoRowsLeft();
    }

    @Test
    @Timeout(90)
    void allExperimentsLeaveNoLabLkStockRowsBehind() throws Exception {
        for (String slug : SLUGS) {
            mvc.perform(experiment(slug, session())).andExpect(status().isOk());
        }
        assertNoRowsLeft();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "optimistic-locking")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/locking-strategies"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("locking-strategies"))
                .andExpect(jsonPath("$.title").value("Locking Strategies Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(9))
                .andExpect(jsonPath("$.scenarios[0].id").value("no-lock"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("No lock: B overwrites A's update and the final stock is 6"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("atomic-update"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("optimistic-version"))
                .andExpect(jsonPath("$.scenarios[3].id").value("optimistic-retry"))
                .andExpect(jsonPath("$.scenarios[4].id").value("pessimistic-nowait"))
                .andExpect(jsonPath("$.scenarios[5].id").value("repeatable-read"))
                .andExpect(jsonPath("$.scenarios[6].id").value("serializable"))
                .andExpect(jsonPath("$.scenarios[7].id").value("advisory-lock"))
                .andExpect(jsonPath("$.scenarios[8].id").value("compare"))
                .andExpect(jsonPath("$.scenarios[8].kind").value("COMPARE"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/locking-strategies").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Locking Strategies Labı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Kilit yok: B A güncellemesinin üzerine yazar ve son stock 6 olur"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("Version kontrolü B bayat UPDATE ifadesini reddeder ve son stock 7 kalır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[8].id").value("lk-strategies"))
                .andExpect(jsonPath("$.groups[9].modules[8].title").value("Locking Strategies"))
                .andExpect(jsonPath("$.groups[9].modules[8].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[8].laboratoryIds[0]").value("locking-strategies"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[8].title").value("Locking Strategies"))
                .andExpect(
                        jsonPath("$.groups[9].modules[8].description")
                                .value(
                                        "Locking strategies: PostgreSQL üzerinde kilit yok, atomik UPDATE, optimistic version ve yeniden deneme, FOR UPDATE NOWAIT, REPEATABLE READ, SERIALIZABLE ve advisory lock altında aynı lost update yarışının karşılaştırılması"));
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
            assertThat(step.data()).containsKey("lockingStrategiesStep");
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
                .containsOnlyKeys("lockingStrategiesStep", "rowsLeftAfterCleanup")
                .containsEntry("lockingStrategiesStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);

        TraceEvent checked = events.get(expectedSteps + 1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " locking strategy facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts);
        assertAllCalculationRowsExact(List.of(checked));
        return events;
    }

    private static void assertStepTitles(List<TraceEvent> events, String... expectedTitles) {
        assertThat(events).extracting(TraceEvent::title).containsExactly(expectedTitles);
    }

    /** Only the lab's own events: the checked notes of this service, whose data carries the calculations. */
    private List<TraceEvent> checkedEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
    }

    private void assertAllCalculationsExact(String session, int expectedCheckedEvents) {
        List<TraceEvent> checked = checkedEvents(session);
        assertThat(checked).hasSize(expectedCheckedEvents);
        assertAllCalculationRowsExact(checked);
    }

    private static void assertAllCalculationRowsExact(List<TraceEvent> checked) {
        for (TraceEvent event : checked) {
            assertThat(calculationRows(event)).isNotEmpty().allSatisfy(row -> {
                assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
                assertThat(row).containsEntry("exact", true);
                assertThat(row.get("value")).isEqualTo(row.get("expected"));
            });
        }
    }

    private void assertNoRowsLeft() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_lk_stock", Long.class))
                .isZero();
    }

    private static String normalize(String sql) {
        return sql == null ? "" : sql.replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    private static List<TraceEvent> subList(List<TraceEvent> events, int count) {
        return events.subList(0, count);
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
        return "strategies-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("lockingStrategiesStep")
                                || e.data().containsKey("calculations")))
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
}
