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

import com.javadeeplab.database.nplusone.service.impl.NPlusOneLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/** JPA-02 (#116): the N+1 query lab runs without login on PostgreSQL, counts real SQL statements and stays read-only. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class NPlusOneLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/n-plus-one/";
    private static final String LAB_ID = "n-plus-one";
    private static final String SERVICE_CLASS = NPlusOneLabServiceImpl.class.getName();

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
    void naiveLoopRunsOneHundredAndOneStatements() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "naive-loop")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "naive-loop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("naive-loop"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "SQL statements", "Integer", "101", "101"))
                .andExpect(row(1, "orders loaded", "Integer", "100", "100"))
                .andExpect(row(2, "order lines loaded", "Integer", "200", "200"));

        TraceEvent queries = assertExperimentNotes(session, "naiveLoop", "naive-loop", 101);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(3);
        assertThat(sample)
                .allSatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).startsWith("select"));
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).contains("lab_n1_order");
        assertThat(sample.get(1).toLowerCase(Locale.ROOT)).contains("lab_n1_order_line");
        assertThat(sample).allSatisfy(sql -> assertThat(sql.length()).isLessThanOrEqualTo(300));
        assertThat(sqlEventCount(session)).isEqualTo(101);
    }

    @Test
    void joinFetchLoadsEverythingInOneStatement() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "join-fetch")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "join-fetch"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("join-fetch"))
                .andExpect(row(0, "SQL statements", "Integer", "1", "1"))
                .andExpect(row(1, "orders loaded", "Integer", "100", "100"))
                .andExpect(row(2, "order lines loaded", "Integer", "200", "200"));

        TraceEvent queries = assertExperimentNotes(session, "joinFetch", "join-fetch", 1);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(1);
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).startsWith("select").contains("lab_n1_order_line");
        assertThat(sqlEventCount(session)).isEqualTo(1);
    }

    @Test
    void entityGraphLoadsTheLinesInOneStatement() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "entity-graph")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "entity-graph"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("entity-graph"))
                .andExpect(row(0, "SQL statements", "Integer", "1", "1"))
                .andExpect(row(1, "orders loaded", "Integer", "100", "100"))
                .andExpect(row(2, "order lines loaded", "Integer", "200", "200"));

        TraceEvent queries = assertExperimentNotes(session, "entityGraph", "entity-graph", 1);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(1);
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).startsWith("select").contains("lab_n1_order_line");
        assertThat(sqlEventCount(session)).isEqualTo(1);
    }

    @Test
    void batchSizeLoadsTheLinesInFourGroupsPlusTheOrderQuery() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "batch-size")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "batch-size"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("batch-size"))
                .andExpect(row(0, "SQL statements", "Integer", "5", "5"))
                .andExpect(row(1, "orders loaded", "Integer", "100", "100"))
                .andExpect(row(2, "order lines loaded", "Integer", "200", "200"));

        TraceEvent queries = assertExperimentNotes(session, "batchSize", "batch-size", 5);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(3);
        assertThat(sample)
                .allSatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).startsWith("select"));
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).contains("lab_n1_order");
        assertThat(sample.get(1).toLowerCase(Locale.ROOT))
                .contains("lab_n1_order_line")
                .contains("= any (");
        assertThat(sqlEventCount(session)).isEqualTo(5);
    }

    @Test
    void dtoProjectionReturnsOneHundredRowsAcrossOneStatementWithoutEntities() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "dto-projection")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "dto-projection"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("dto-projection"))
                .andExpect(row(0, "SQL statements", "Integer", "1", "1"))
                .andExpect(row(1, "orders loaded", "Integer", "100", "100"))
                .andExpect(row(2, "order lines loaded", "Integer", "200", "200"));

        TraceEvent queries = assertExperimentNotes(session, "dtoProjection", "dto-projection", 1);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(1);
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).startsWith("select").contains("group by");
        assertThat(sqlEventCount(session)).isEqualTo(1);
    }

    @Test
    void allExperimentsLeaveTheSeedUnchanged() throws Exception {
        for (String experiment : List.of("naive-loop", "join-fetch", "entity-graph", "batch-size", "dto-projection")) {
            mvc.perform(get(BASE + experiment)
                            .header("X-Lab-Session", session())
                            .header("X-Lab-Id", LAB_ID)
                            .header("X-Lab-Scenario", experiment))
                    .andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_n1_order", Long.class))
                .isEqualTo(100L);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_n1_order_line", Long.class))
                .isEqualTo(200L);
        assertThat(jdbcTemplate.queryForObject("SELECT sum(quantity) FROM lab_n1_order_line", Long.class))
                .isEqualTo(300L);
        assertThat(jdbcTemplate.queryForObject("SELECT min(id) FROM lab_n1_order", Long.class))
                .isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT max(id) FROM lab_n1_order", Long.class))
                .isEqualTo(100L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_n1_order_line WHERE order_id < 1 OR order_id > 100", Long.class))
                .isZero();
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "pattern-regex")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/n-plus-one"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("n-plus-one"))
                .andExpect(jsonPath("$.title").value("N+1 Query Lab"))
                .andExpect(jsonPath("$.scenarios[0].id").value("naive-loop"))
                .andExpect(jsonPath("$.scenarios[0].title").value("A lazy collection in a loop runs 1 + 100 queries"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("BREAK"))
                .andExpect(jsonPath("$.scenarios[1].title").value("JOIN FETCH loads everything in one query"))
                .andExpect(jsonPath("$.scenarios[1].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[2].title").value("@EntityGraph loads the lines in one query"))
                .andExpect(jsonPath("$.scenarios[3].title").value("Batch fetching loads lines in groups"))
                .andExpect(jsonPath("$.scenarios[4].title").value("A DTO projection needs no entities"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/n-plus-one").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("N+1 Sorgu Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Döngüdeki lazy koleksiyon 1 + 100 sorgu çalıştırır"))
                .andExpect(jsonPath("$.scenarios[1].title").value("JOIN FETCH her şeyi tek sorguda yükler"))
                .andExpect(jsonPath("$.scenarios[2].title").value("@EntityGraph satırları tek sorguda yükler"))
                .andExpect(jsonPath("$.scenarios[3].title").value("Batch fetching satırları gruplar halinde yükler"))
                .andExpect(jsonPath("$.scenarios[4].title").value("DTO projection entity değerlerine ihtiyaç duymaz"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].title").value("Database & Transactions"))
                .andExpect(jsonPath("$.groups[9].modules[0].id").value("jpa-lifecycle"))
                .andExpect(jsonPath("$.groups[9].modules[1].id").value("jpa-n-plus-one"))
                .andExpect(jsonPath("$.groups[9].modules[1].title").value("N+1 Queries & Fetching"))
                .andExpect(jsonPath("$.groups[9].modules[1].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[1].laboratoryIds[0]").value("n-plus-one"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[1].title").value("N+1 Sorguları ve Fetching"));
    }

    /** Asserts the two OBSERVED notes of one experiment and returns the queries note. */
    private TraceEvent assertExperimentNotes(String session, String methodName, String slug, int expectedStatements) {
        List<TraceEvent> events = labEvents(session);
        assertThat(events).hasSize(2);
        TraceEvent queries = events.get(0);
        assertThat(queries.eventType()).isEqualTo(EventType.NOTE);
        assertThat(queries.layer()).isEqualTo(Layer.SERVICE);
        assertThat(queries.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(queries.className()).isEqualTo(SERVICE_CLASS);
        assertThat(queries.methodName()).isEqualTo(methodName);
        assertThat(queries.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(queries.title())
                .isEqualTo("N+1 experiment " + slug + ": " + expectedStatements
                        + " SQL statement(s) recorded by the datasource proxy");
        assertThat(queries.explanation()).isNotBlank();
        assertThat(queries.data()).containsOnlyKeys("queries");
        Map<String, Object> queryData = queriesData(queries);
        assertThat(queryData).containsOnlyKeys("strategy", "statements", "sample");
        assertThat(queryData).containsEntry("strategy", slug).containsEntry("statements", expectedStatements);

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(SERVICE_CLASS);
        assertThat(checked.methodName()).isEqualTo(methodName);
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 N+1 query facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        return queries;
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
                        && (e.data().containsKey("queries") || e.data().containsKey("calculations")))
                .toList();
    }

    private long sqlEventCount(String session) {
        String traceId = traceStore.summaries(session, 10).getFirst().traceId();
        return traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.eventType() == EventType.SQL)
                .count();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> queriesData(TraceEvent event) {
        return (Map<String, Object>) event.data().get("queries");
    }

    @SuppressWarnings("unchecked")
    private static List<String> sample(TraceEvent event) {
        return (List<String>) queriesData(event).get("sample");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
