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

import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.ObjectMapper;

/**
 * NEW-04 (#142): the foreign key index lab runs on the read-only Flyway V15 tables {@code lab_fk_parent} (1 000 rows)
 * and {@code lab_fk_child} (50 000 rows, only parents 1..500 have children, no index on {@code parent_id}), measures the
 * child {@code seq_scan} and {@code idx_scan} deltas from {@code pg_stat_xact_user_tables} inside rolled-back
 * transactions, checks a catalog query over {@code pg_constraint} and {@code pg_index} and leaves no
 * {@code lab_fk_idx_%} index or changed row behind.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class FkIndexLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/fk-index/";
    private static final String LAB_ID = "fk-index";
    private static final String SERVICE_CLASS = FkIndexLabServiceImpl.class.getName();
    private static final List<String> SLUGS = List.of("no-index", "with-index", "batch-delete", "find-missing");
    private static final String INDEX_NAME = "lab_fk_idx_[0-9a-f]{8}";
    private static final String NO_INDEX_TITLE =
            "no-index: deleting a parent with no children still makes PostgreSQL scan the whole child table once";
    private static final String NO_INDEX_TITLE_TR =
            "no-index: child satırı olmayan bir parent silmek PostgreSQL'in yine de tüm child tablosunu bir kez taramasına neden olur";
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
    void seedMatchesMigrationAndHasNoIndexOnParentId() {
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_fk_parent", Long.class))
                .isEqualTo(1000L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_fk_child", Long.class))
                .isEqualTo(50000L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_fk_child WHERE parent_id BETWEEN 501 AND 1000", Long.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_fk_parent p WHERE NOT EXISTS"
                                + " (SELECT 1 FROM lab_fk_child c WHERE c.parent_id = p.id)",
                        Long.class))
                .isEqualTo(500L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_fk_child'"
                                + " AND indexdef LIKE '%(parent_id)%'",
                        Long.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_constraint WHERE conname = 'lab_fk_child_parent_fk'"
                                + " AND contype = 'f'",
                        Long.class))
                .isEqualTo(1L);
    }

    @Test
    @Timeout(30)
    void noIndexScansTheWholeChildTableOnceForOneChildlessParent() throws Exception {
        String session = session();
        performWithinLimit(experiment("no-index", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("no-index"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "child seq_scan delta", "Integer", "1", "1"))
                .andExpect(row(1, "child idx_scan delta", "Integer", "0", "0"))
                .andExpect(row(2, "deleted rows", "Integer", "1", "1"))
                .andExpect(row(3, "lab_fk_parent rows after request", "Integer", "1000", "1000"))
                .andExpect(row(4, "lab_fk_child rows after request", "Integer", "50000", "50000"))
                .andExpect(row(5, "rows unchanged after request", "Boolean", "true", "true"))
                .andExpect(row(6, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "noIndex", 1, 7);
        TraceEvent step = events.get(0);
        assertThat(step.data()).containsEntry("fkStep", "delete-without-index");
        assertCounterDeltas(step, 1, 0, 1);
        assertThat(normalize((String) step.data().get("sql")))
                .contains("delete from lab_fk_parent where id = ?")
                .contains("pg_stat_xact_user_tables");
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertTablesUntouched();
    }

    @Test
    @Timeout(30)
    void withIndexTurnsTheForeignKeyCheckIntoOneIndexScan() throws Exception {
        String session = session();
        performWithinLimit(experiment("with-index", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("with-index"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "child seq_scan delta", "Integer", "0", "0"))
                .andExpect(row(1, "child idx_scan delta", "Integer", "1", "1"))
                .andExpect(row(2, "deleted rows", "Integer", "1", "1"))
                .andExpect(row(3, "lab_fk_parent rows after request", "Integer", "1000", "1000"))
                .andExpect(row(4, "lab_fk_child rows after request", "Integer", "50000", "50000"))
                .andExpect(row(5, "rows unchanged after request", "Boolean", "true", "true"))
                .andExpect(row(6, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "withIndex", 2, 7);
        TraceEvent create = events.get(0);
        TraceEvent delete = events.get(1);
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(create.data()).containsEntry("fkStep", "create-index").containsEntry("indexName", indexName);
        assertThat(normalize((String) create.data().get("sql")))
                .contains("create index " + indexName)
                .contains("on lab_fk_child (parent_id)");
        assertThat(delete.data()).containsEntry("fkStep", "delete-with-index").containsEntry("indexName", indexName);
        assertCounterDeltas(delete, 0, 1, 1);
        assertThat(normalize((String) delete.data().get("sql"))).contains("delete from lab_fk_parent where id = ?");
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertTablesUntouched();
    }

    @Test
    @Timeout(30)
    void batchDeleteScansTwentyTimesWithoutAnIndexAndTwentyIndexScansWithOne() throws Exception {
        String session = session();
        performWithinLimit(experiment("batch-delete", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("batch-delete"))
                .andExpect(jsonPath("$.calculations.length()").value(10))
                .andExpect(row(0, "without index seq_scan delta", "Integer", "20", "20"))
                .andExpect(row(1, "without index idx_scan delta", "Integer", "0", "0"))
                .andExpect(row(2, "without index deleted rows", "Integer", "20", "20"))
                .andExpect(row(3, "with index seq_scan delta", "Integer", "0", "0"))
                .andExpect(row(4, "with index idx_scan delta", "Integer", "20", "20"))
                .andExpect(row(5, "with index deleted rows", "Integer", "20", "20"))
                .andExpect(row(6, "lab_fk_parent rows after request", "Integer", "1000", "1000"))
                .andExpect(row(7, "lab_fk_child rows after request", "Integer", "50000", "50000"))
                .andExpect(row(8, "rows unchanged after request", "Boolean", "true", "true"))
                .andExpect(row(9, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "batchDelete", 3, 10);
        TraceEvent without = events.get(0);
        TraceEvent create = events.get(1);
        TraceEvent with = events.get(2);
        String indexName = (String) create.data().get("indexName");
        assertThat(indexName).matches(INDEX_NAME);
        assertThat(without.data()).containsEntry("fkStep", "delete-without-index-batch");
        assertCounterDeltas(without, 20, 0, 20);
        assertThat(normalize((String) without.data().get("sql")))
                .contains("delete from lab_fk_parent where id between ? and ?");
        assertThat(create.data()).containsEntry("fkStep", "create-index").containsEntry("indexName", indexName);
        assertThat(with.data())
                .containsEntry("fkStep", "delete-with-index-batch")
                .containsEntry("indexName", indexName);
        assertCounterDeltas(with, 0, 20, 20);
        assertThat(normalize((String) with.data().get("sql")))
                .contains("delete from lab_fk_parent where id between ? and ?");
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertTablesUntouched();
    }

    @Test
    @Timeout(30)
    void findMissingReturnsTheForeignKeyOnLabFkChildWithoutAParentIdIndex() throws Exception {
        String session = session();
        performWithinLimit(experiment("find-missing", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("find-missing"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "missing FK index rows", "Integer", "1", "1"))
                .andExpect(row(1, "table", "String", "lab_fk_child", "lab_fk_child"))
                .andExpect(row(2, "constraint", "String", "lab_fk_child_parent_fk", "lab_fk_child_parent_fk"))
                .andExpect(row(3, "leading FK column", "String", "parent_id", "parent_id"))
                .andExpect(row(4, "lab_fk_parent rows after request", "Integer", "1000", "1000"))
                .andExpect(row(5, "lab_fk_child rows after request", "Integer", "50000", "50000"))
                .andExpect(row(6, "rows unchanged after request", "Boolean", "true", "true"))
                .andExpect(row(7, "lab indexes left after rollback", "Integer", "0", "0"));

        List<TraceEvent> events = assertExperimentNotes(session, "findMissing", 1, 8);
        TraceEvent step = events.get(0);
        assertThat(step.data()).containsEntry("fkStep", "find-missing").containsEntry("missingCount", 1);
        assertThat(missingRows(step))
                .containsExactly(Map.of(
                        "table", "lab_fk_child",
                        "constraint", "lab_fk_child_parent_fk",
                        "columns", "parent_id"));
        assertThat(normalize((String) step.data().get("sql")))
                .contains("pg_constraint")
                .contains("contype = 'f'")
                .contains("lab_fk_%")
                .contains("pg_index");
        assertSqlRecorded(session);
        assertAllCalculationsExact(session);
        assertTablesUntouched();
    }

    @Test
    @Timeout(90)
    void everyExperimentLeavesNoLabIndexBehindAndKeepsAllRows() throws Exception {
        for (String slug : SLUGS) {
            performWithinLimit(experiment(slug, session())).andExpect(status().isOk());
        }
        assertTablesUntouched();
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_fk_child'", Long.class))
                .isEqualTo(1L);
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "missing-index")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/fk-index"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("fk-index"))
                .andExpect(jsonPath("$.title").value("Foreign Key Index Lab"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios.length()").value(4))
                .andExpect(jsonPath("$.scenarios[0].id").value("no-index"))
                .andExpect(jsonPath("$.scenarios[0].title").value(NO_INDEX_TITLE))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].id").value("with-index"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].id").value("batch-delete"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[3].id").value("find-missing"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("COMPARE"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/fk-index").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Foreign Key Index Labı"))
                .andExpect(jsonPath("$.description")
                        .value(org.hamcrest.Matchers.hasLength(org.hamcrest.Matchers.lessThan(450))))
                .andExpect(jsonPath("$.scenarios[0].title").value(NO_INDEX_TITLE_TR))
                .andExpect(
                        jsonPath("$.scenarios[2].title")
                                .value(
                                        "batch-delete: child satırı olmayan 20 parent indekssiz 20 child taraması, indeksle 20 index scan tetikler"))
                .andExpect(
                        jsonPath("$.scenarios[3].title")
                                .value(
                                        "find-missing: katalog sorgusu lab_fk_child üzerinde parent_id indeksi olmayan foreign key kısıtını bulur"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[13].id").value("db-fk-index"))
                .andExpect(jsonPath("$.groups[9].modules[13].title").value("Foreign Key Index"))
                .andExpect(jsonPath("$.groups[9].modules[13].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[13].laboratoryIds[0]").value("fk-index"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[13].title").value("Foreign Key Index"))
                .andExpect(jsonPath("$.groups[9].modules[13].description")
                        .value("Foreign key indeksleri: PostgreSQL bir foreign key kısıtının child tarafında indeks"
                                + " oluşturmaz, bu yüzden bir parent silindiğinde RI triggerı tüm child tablosunu"
                                + " tarar; pg_stat_xact_user_tables sayaçlarıyla PostgreSQL üzerinde ölçülür"));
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
            assertThat(step.data()).containsKey("fkStep");
        }
        TraceEvent rollback = events.get(expectedSteps);
        assertThat(rollback.eventType()).isEqualTo(EventType.NOTE);
        assertThat(rollback.layer()).isEqualTo(Layer.SERVICE);
        assertThat(rollback.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(rollback.className()).isEqualTo(SERVICE_CLASS);
        assertThat(rollback.methodName()).isEqualTo(methodName);
        assertThat(rollback.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(rollback.title()).isEqualTo("Rolled back the transaction: 0 lab indexes left on lab_fk_child");
        assertThat(rollback.data())
                .containsOnlyKeys("fkStep", "indexName", "labIndexesLeft")
                .containsEntry("fkStep", "rollback")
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
                .isEqualTo("Checked " + expectedFacts + " foreign key index facts; 0 differ from the observed results");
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

    /**
     * The raw counters before a DELETE can already be non-zero on a pooled backend whose earlier statistics were not
     * flushed yet, so the assertion checks that after - before equals the expected delta and that the reported delta
     * matches it.
     */
    private static void assertCounterDeltas(TraceEvent event, int seqScanDelta, int idxScanDelta, int deletedRows) {
        Map<String, Object> data = event.data();
        assertThat(data)
                .containsEntry("childTable", "lab_fk_child")
                .containsEntry("seqScanDelta", seqScanDelta)
                .containsEntry("idxScanDelta", idxScanDelta)
                .containsEntry("deletedRows", deletedRows);
        assertThat((Integer) data.get("seqScanAfter") - (Integer) data.get("seqScanBefore"))
                .isEqualTo(seqScanDelta);
        assertThat((Integer) data.get("idxScanAfter") - (Integer) data.get("idxScanBefore"))
                .isEqualTo(idxScanDelta);
    }

    private void assertTablesUntouched() {
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM pg_indexes WHERE tablename = 'lab_fk_child'"
                                + " AND indexname LIKE 'lab_fk_idx_%'",
                        Long.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_fk_parent", Long.class))
                .isEqualTo(1000L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_fk_child", Long.class))
                .isEqualTo(50000L);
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
        return "fk-index-" + UUID.randomUUID().toString().replace("-", "");
    }

    private String traceId(String session) {
        return traceStore.summaries(session, 10).getFirst().traceId();
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceId(session)).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("fkStep") || e.data().containsKey("calculations")))
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> missingRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("missing");
    }
}
