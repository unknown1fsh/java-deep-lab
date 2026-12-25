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

import com.javadeeplab.database.plan.service.impl.ExecutionPlanLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * SQL-01 (#136): the execution plan lab runs {@code EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON)} on the seeded
 * {@code lab_plan_order} table (20 000 rows, Flyway V13 with ANALYZE inside the migration), creates its uniquely named
 * index inside a rolled-back transaction, checks every calculation against PostgreSQL 18's real plan, reports the plan
 * tree as readable lines plus the execution time only in note data, and leaves no {@code lab_plan_idx_%} index behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class ExecutionPlanLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/execution-plan/";
    private static final String LAB_ID = "execution-plan";
    private static final String SERVICE_CLASS = ExecutionPlanLabServiceImpl.class.getName();
    private static final List<String> SLUGS =
            List.of("no-index", "with-index", "low-selectivity", "function-on-column", "expression-index");
    private static final String INDEX_NAME = "lab_plan_idx_[0-9a-f]{8}";
    private static final ObjectMapper MAPPER = new ObjectMapper();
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
    @Timeout(30)
    void noIndexPlansASeqScanForOneOrder() throws Exception {
        String session = session();
        performWithinLimit(experiment("no-index", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("no-index"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "scan node", "String", "Seq Scan", "Seq Scan"))
                .andExpect(row(1, "index used", "Boolean", "false", "false"))
                .andExpect(row(2, "rows returned", "Integer", "1", "1"))
                .andExpect(row(3, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "noIndex", 1, 4);
        TraceEvent explain = events.get(0);
        assertThat(explain.data()).containsEntry("planStep", "explain").containsEntry("scanNode", "Seq Scan");
        assertThat(explain.data()).containsEntry("indexUsed", false).containsEntry("actualRows", 1);
        assertThat(normalize((String) explain.data().get("sql")))
                .contains("explain (analyze, buffers, format json)")
                .contains("select * from lab_plan_order where order_no = ?");
        assertPlanLines(explain, "Seq Scan on lab_plan_order");
        assertThat(explain.data().get("executionTimeMs")).isInstanceOf(Number.class);
        assertThat(noLineNames(explain, "lab_plan_idx_")).isTrue();
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertNoLabIndexesLeft();
    }

    @Test
    @Timeout(30)
    void withIndexSwitchesTheSameQueryFromSeqScanToIndexScanForLessCost() throws Exception {
        String session = session();
        performWithinLimit(experiment("with-index", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("with-index"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "scan node", "String", "Index Scan", "Index Scan"))
                .andExpect(row(1, "index used", "Boolean", "true", "true"))
                .andExpect(row(2, "rows returned", "Integer", "1", "1"))
                .andExpect(informationalNumberRow(3, "total cost before index"))
                .andExpect(informationalNumberRow(4, "total cost after index"))
                .andExpect(row(5, "cost after index is lower", "Boolean", "true", "true"))
                .andExpect(row(6, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "withIndex", 3, 7);
        TraceEvent before = events.get(0);
        TraceEvent create = events.get(1);
        TraceEvent after = events.get(2);
        assertThat(before.data()).containsEntry("planStep", "explain-before").containsEntry("scanNode", "Seq Scan");
        assertThat(after.data()).containsEntry("planStep", "explain-after").containsEntry("scanNode", "Index Scan");
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(before.data()).containsEntry("indexName", indexName).containsEntry("indexUsed", false);
        assertThat(after.data())
                .containsEntry("indexName", indexName)
                .containsEntry("indexUsed", true)
                .containsEntry("scanIndexName", indexName);
        assertThat(normalize((String) create.data().get("sql")))
                .contains("create index " + indexName)
                .contains("on lab_plan_order (order_no)");
        assertPlanLines(before, "Seq Scan on lab_plan_order");
        assertPlanLines(after, "Index Scan using " + indexName + " on lab_plan_order");
        assertThat(costBefore(events)).isGreaterThan(costAfter(events));
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertNoLabIndexesLeft();
    }

    @Test
    @Timeout(30)
    void lowSelectivityIgnoresTheStatusIndexAndKeepsTheSeqScanWithNineteenThousandRows() throws Exception {
        String session = session();
        performWithinLimit(experiment("low-selectivity", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("low-selectivity"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "scan node", "String", "Seq Scan", "Seq Scan"))
                .andExpect(row(1, "index used", "Boolean", "false", "false"))
                .andExpect(row(2, "rows returned", "Integer", "19000", "19000"))
                .andExpect(informationalNumberRow(3, "total cost with Seq Scan"))
                .andExpect(informationalNumberRow(4, "total cost with index forced"))
                .andExpect(row(5, "index plan would cost more", "Boolean", "true", "true"))
                .andExpect(row(6, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "lowSelectivity", 4, 7);
        TraceEvent before = events.get(0);
        TraceEvent create = events.get(1);
        TraceEvent after = events.get(2);
        TraceEvent forced = events.get(3);
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(before.data()).containsEntry("planStep", "explain-before").containsEntry("scanNode", "Seq Scan");
        assertThat(after.data())
                .containsEntry("planStep", "explain-after")
                .containsEntry("scanNode", "Seq Scan")
                .containsEntry("indexUsed", false)
                .containsEntry("actualRows", 19000);
        assertThat(forced.data())
                .containsEntry("planStep", "explain-forced")
                .containsEntry("scanNode", "Bitmap Heap Scan")
                .containsEntry("indexUsed", true)
                .containsEntry("actualRows", 19000);
        assertThat(normalize((String) create.data().get("sql")))
                .contains("create index " + indexName)
                .contains("on lab_plan_order (status)");
        assertPlanLines(before, "Seq Scan on lab_plan_order");
        assertPlanLines(after, "Seq Scan on lab_plan_order");
        assertThat(noLineNames(after, indexName)).isTrue();
        assertPlanLines(forced, "Bitmap Heap Scan on lab_plan_order");
        assertThat(planLines(forced)).hasSize(2);
        assertThat(planLines(forced).get(1)).startsWith("  Bitmap Index Scan using " + indexName + "  (cost=");
        assertThat(costForced(events)).isGreaterThan(costAfter(events));
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertNoLabIndexesLeft();
    }

    @Test
    @Timeout(30)
    void functionOnColumnCannotUseThePlainEmailIndex() throws Exception {
        String session = session();
        performWithinLimit(experiment("function-on-column", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("function-on-column"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "scan node", "String", "Seq Scan", "Seq Scan"))
                .andExpect(row(1, "index used", "Boolean", "false", "false"))
                .andExpect(row(2, "rows returned", "Integer", "1", "1"))
                .andExpect(row(3, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "functionOnColumn", 3, 4);
        TraceEvent create = events.get(1);
        TraceEvent after = events.get(2);
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(after.data())
                .containsEntry("planStep", "explain-after")
                .containsEntry("scanNode", "Seq Scan")
                .containsEntry("indexUsed", false)
                .containsEntry("actualRows", 1);
        assertThat(normalize((String) create.data().get("sql")))
                .contains("create index " + indexName)
                .contains("on lab_plan_order (email)");
        assertThat(normalize((String) after.data().get("sql"))).contains("lower(email) = ?");
        assertPlanLines(after, "Seq Scan on lab_plan_order");
        assertThat(noLineNames(after, indexName)).isTrue();
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertNoLabIndexesLeft();
    }

    @Test
    @Timeout(30)
    void expressionIndexIsUsedByTheSameLowerEmailQuery() throws Exception {
        String session = session();
        performWithinLimit(experiment("expression-index", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("expression-index"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(jsonPath("$.calculations[0].expression").value("scan node"))
                .andExpect(jsonPath("$.calculations[0].type").value("String"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(row(1, "index used", "Boolean", "true", "true"))
                .andExpect(row(2, "rows returned", "Integer", "1", "1"))
                .andExpect(informationalNumberRow(3, "total cost before index"))
                .andExpect(informationalNumberRow(4, "total cost after index"))
                .andExpect(row(5, "cost after index is lower", "Boolean", "true", "true"))
                .andExpect(row(6, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "expressionIndex", 3, 7);
        TraceEvent before = events.get(0);
        TraceEvent create = events.get(1);
        TraceEvent after = events.get(2);
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(before.data()).containsEntry("planStep", "explain-before").containsEntry("scanNode", "Seq Scan");
        assertThat(after.data())
                .containsEntry("planStep", "explain-after")
                .containsEntry("indexName", indexName)
                .containsEntry("indexUsed", true)
                .containsEntry("actualRows", 1);
        assertThat(after.data().get("scanNode")).isIn("Index Scan", "Bitmap Heap Scan");
        assertThat(normalize((String) create.data().get("sql")))
                .contains("create index " + indexName)
                .contains("on lab_plan_order (lower(email))");
        assertPlanLines(before, "Seq Scan on lab_plan_order");
        assertThat(planLines(after)).anySatisfy(line -> assertThat(line).contains(indexName));
        assertThat(costBefore(events)).isGreaterThan(costAfter(events));
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertNoLabIndexesLeft();
    }

    @Test
    @Timeout(90)
    void everyExperimentLeavesNoLabIndexBehindAndKeepsAllTwentyThousandRows() throws Exception {
        for (String slug : SLUGS) {
            performWithinLimit(experiment(slug, session())).andExpect(status().isOk());
        }
        assertNoLabIndexesLeft();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_plan_order", Long.class))
                .isEqualTo(20000L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_plan_order'", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "no-indexes")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/execution-plan"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("execution-plan"))
                .andExpect(jsonPath("$.title").value("Execution Plan Lab"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios.length()").value(5))
                .andExpect(jsonPath("$.scenarios[0].id").value("no-index"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("with-index"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("low-selectivity"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[3].id").value("function-on-column"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[4].id").value("expression-index"))
                .andExpect(jsonPath("$.scenarios[4].kind").value("FIX"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/execution-plan").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Execution Plan Labı"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("İndeks yok: PostgreSQL 20 000 satırın tamamını Seq Scan ile tarar"))
                .andExpect(
                        jsonPath("$.scenarios[2].title")
                                .value(
                                        "Düşük seçicilik: status = NEW 20 000 satırın 19 000 tanesiyle eşleştiği için planlayıcı status indeksini yok sayar"))
                .andExpect(
                        jsonPath("$.scenarios[4].title")
                                .value(
                                        "lower(email) üzerindeki ifade indeksi aynı lower(email) sorgusu tarafından kullanılır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[10].id").value("db-execution-plan"))
                .andExpect(jsonPath("$.groups[9].modules[10].title").value("Execution Plan"))
                .andExpect(jsonPath("$.groups[9].modules[10].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[10].laboratoryIds[0]").value("execution-plan"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[10].title").value("Execution Plan"))
                .andExpect(
                        jsonPath("$.groups[9].modules[10].description")
                                .value(
                                        "Execution plans: PostgreSQL üzerinde EXPLAIN (ANALYZE, BUFFERS, FORMAT JSON) ile Seq Scan ve Index Scan, düşük seçicilik, indeksli sütunlarda fonksiyonlar ve ifade indeksleri"));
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
            assertThat(step.data()).containsKey("planStep");
        }
        TraceEvent rollback = events.get(expectedSteps);
        assertThat(rollback.eventType()).isEqualTo(EventType.NOTE);
        assertThat(rollback.layer()).isEqualTo(Layer.SERVICE);
        assertThat(rollback.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(rollback.className()).isEqualTo(SERVICE_CLASS);
        assertThat(rollback.methodName()).isEqualTo(methodName);
        assertThat(rollback.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(rollback.title()).isEqualTo("Rolled back the transaction: 0 lab indexes left on lab_plan_order");
        assertThat(rollback.data())
                .containsOnlyKeys("planStep", "indexName", "labIndexesLeft")
                .containsEntry("planStep", "rollback")
                .containsEntry("labIndexesLeft", 0);
        assertThat((String) rollback.data().get("indexName")).matches(INDEX_NAME);

        TraceEvent checked = events.get(expectedSteps + 1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " execution plan facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts);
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
                assertThat((String) row.get("expression")).doesNotContainIgnoringCase("time");
            });
        }
    }

    private void assertNoLabIndexesLeft() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_plan_order'"
                                + " AND indexname LIKE 'lab_plan_idx_%'",
                        Long.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_plan_order", Long.class))
                .isEqualTo(20000L);
    }

    @SuppressWarnings("unchecked")
    private static void assertPlanLines(TraceEvent event, String firstLinePrefix) {
        Object lines = event.data().get("planLines");
        assertThat(lines).isInstanceOf(List.class);
        List<String> planLines = (List<String>) lines;
        assertThat(planLines).isNotEmpty();
        assertThat(planLines.getFirst()).startsWith(firstLinePrefix);
    }

    @SuppressWarnings("unchecked")
    private static List<String> planLines(TraceEvent event) {
        return (List<String>) event.data().get("planLines");
    }

    @SuppressWarnings("unchecked")
    private static boolean noLineNames(TraceEvent event, String needle) {
        return ((List<String>) event.data().get("planLines")).stream().noneMatch(line -> line.contains(needle));
    }

    private static double costBefore(List<TraceEvent> events) {
        return (Double) events.get(0).data().get("totalCost");
    }

    private static double costAfter(List<TraceEvent> events) {
        return (Double) events.get(2).data().get("totalCost");
    }

    private static double costForced(List<TraceEvent> events) {
        return (Double) events.get(3).data().get("totalCost");
    }

    private long sqlEventCount(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    private void assertSqlRecorded(String session) {
        assertThat(sqlEventCount(session)).isPositive();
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

    private static ResultMatcher informationalNumberRow(int index, String expression) {
        return result -> {
            jsonPath("$.calculations[" + index + "].expression")
                    .value(expression)
                    .match(result);
            jsonPath("$.calculations[" + index + "].type").value("Number").match(result);
            jsonPath("$.calculations[" + index + "].exact").value(true).match(result);
            JsonNode row = MAPPER.readTree(result.getResponse().getContentAsString())
                    .get("calculations")
                    .get(index);
            String value = row.get("value").asString();
            assertThat(value).matches("\\d+\\.\\d{2}");
            assertThat(row.get("expected").asString()).isEqualTo(value);
        };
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
        return "execution-plan-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("planStep") || e.data().containsKey("calculations")))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
