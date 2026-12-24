package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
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

import com.javadeeplab.database.specification.service.impl.SpecificationLabServiceImpl;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

/**
 * SPEC-01 (#118): the Dynamic Query Builder lab runs without login on PostgreSQL, rejects forbidden fields before any
 * SQL, counts Page versus Slice statements and reads the real EXPLAIN plan.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class SpecificationLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/database/specifications/";
    private static final String LAB_ID = "specifications";
    private static final String SERVICE_CLASS = SpecificationLabServiceImpl.class.getName();
    private static final String AND_FILTER = "AND(category = BOOKS, price >= 30.00)";
    private static final String OR_TREE = "AND(OR(category = BOOKS, price < 15.00), NOT(name LIKE %Java%))";
    private static final String REJECTED_FIELD = "AND(category = BOOKS, internalCost < 25.00)";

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
    void andFilterRunsOneStatementAndMatchesThirteenProducts() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "and-filter")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "and-filter"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("and-filter"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "filter tree", "String", AND_FILTER, AND_FILTER))
                .andExpect(row(1, "SQL statements", "Integer", "1", "1"))
                .andExpect(row(2, "matching rows", "Integer", "13", "13"));

        TraceEvent queries = assertExperimentNotes(session, "andFilter", "and-filter", 1, 3);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(1);
        assertThat(sample.get(0).toLowerCase(Locale.ROOT)).startsWith("select").contains("lab_spec_product");
        assertThat(sqlEventCount(session)).isEqualTo(1);
    }

    @Test
    void orTreeRunsOneStatementAndMatchesTwentyTwoProducts() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "or-tree")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "or-tree"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("or-tree"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(row(0, "filter tree", "String", OR_TREE, OR_TREE))
                .andExpect(row(1, "SQL statements", "Integer", "1", "1"))
                .andExpect(row(2, "matching rows", "Integer", "22", "22"));

        assertExperimentNotes(session, "orTree", "or-tree", 1, 3);
        assertThat(sqlEventCount(session)).isEqualTo(1);
    }

    @Test
    void rejectedFieldRunsZeroStatementsAndReturnsNoRows() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "rejected-field")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "rejected-field"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("rejected-field"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "filter tree", "String", REJECTED_FIELD, REJECTED_FIELD))
                .andExpect(row(1, "rejected field", "String", "internalCost", "internalCost"))
                .andExpect(row(2, "SQL statements", "Integer", "0", "0"))
                .andExpect(row(3, "matching rows", "Integer", "0", "0"));

        TraceEvent queries = assertExperimentNotes(session, "rejectedField", "rejected-field", 0, 4);
        assertThat(sample(queries)).isEmpty();
        assertThat(sqlEventCount(session)).isZero();
    }

    @Test
    void pageRunsTwoStatementsAndSliceRunsOneForTheSameFilter() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "page-vs-slice")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "page-vs-slice"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("page-vs-slice"))
                .andExpect(jsonPath("$.calculations.length()").value(7))
                .andExpect(row(0, "filter tree", "String", AND_FILTER, AND_FILTER))
                .andExpect(row(1, "SQL statements (Page)", "Integer", "2", "2"))
                .andExpect(row(2, "SQL statements (Slice)", "Integer", "1", "1"))
                .andExpect(row(3, "matching rows", "Integer", "13", "13"))
                .andExpect(row(4, "page content rows", "Integer", "5", "5"))
                .andExpect(row(5, "slice content rows", "Integer", "5", "5"))
                .andExpect(row(6, "slice has next", "Boolean", "true", "true"));

        TraceEvent queries = assertExperimentNotes(session, "pageVsSlice", "page-vs-slice", 3, 7);
        List<String> sample = sample(queries);
        assertThat(sample)
                .allSatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).startsWith("select"))
                .anySatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).contains("count("))
                .allSatisfy(sql -> assertThat(sql.length()).isLessThanOrEqualTo(300));
        assertThat(sqlEventCount(session)).isEqualTo(3);
    }

    @Test
    void explainReportsSeqScanOnLabSpecProduct() throws Exception {
        String session = session();
        mvc.perform(get(BASE + "explain")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", "explain"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("explain"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "filter tree", "String", AND_FILTER, AND_FILTER))
                .andExpect(row(1, "SQL statements", "Integer", "2", "2"))
                .andExpect(row(2, "matching rows", "Integer", "13", "13"))
                .andExpect(row(3, "plan node type", "String", "Seq Scan", "Seq Scan"))
                .andExpect(row(4, "plan relation", "String", "lab_spec_product", "lab_spec_product"));

        TraceEvent queries = assertExperimentNotes(session, "explain", "explain", 2, 5);
        List<String> sample = sample(queries);
        assertThat(sample).hasSize(2);
        assertThat(sample)
                .allSatisfy(sql -> assertThat(sql.toLowerCase(Locale.ROOT)).doesNotContain("books"));
        assertThat(sqlEventCount(session)).isEqualTo(2);
    }

    @Test
    void allExperimentsLeaveTheSeedUnchanged() throws Exception {
        for (String experiment : List.of("and-filter", "or-tree", "rejected-field", "page-vs-slice", "explain")) {
            mvc.perform(get(BASE + experiment)
                            .header("X-Lab-Session", session())
                            .header("X-Lab-Id", LAB_ID)
                            .header("X-Lab-Scenario", experiment))
                    .andExpect(status().isOk());
        }
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_spec_product", Long.class))
                .isEqualTo(60L);
        assertThat(jdbcTemplate.queryForObject("SELECT min(id) FROM lab_spec_product", Long.class))
                .isEqualTo(1L);
        assertThat(jdbcTemplate.queryForObject("SELECT max(id) FROM lab_spec_product", Long.class))
                .isEqualTo(60L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_spec_product WHERE category = 'BOOKS'", Long.class))
                .isEqualTo(20L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_spec_product WHERE category = 'GAMES'", Long.class))
                .isEqualTo(20L);
        assertThat(jdbcTemplate.queryForObject(
                        "SELECT count(*) FROM lab_spec_product WHERE category = 'TOOLS'", Long.class))
                .isEqualTo(20L);
        assertThat(jdbcTemplate.queryForObject("SELECT name FROM lab_spec_product WHERE id = 7", String.class))
                .isEqualTo("Java Product 07");
        assertThat(jdbcTemplate.queryForObject("SELECT price FROM lab_spec_product WHERE id = 3", BigDecimal.class))
                .isEqualByComparingTo("31.00");
        assertThat(jdbcTemplate.queryForObject("SELECT stock FROM lab_spec_product WHERE id = 7", Integer.class))
                .isEqualTo(17);
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "regex-injection")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderDatabase() throws Exception {
        mvc.perform(get("/api/v1/laboratories/specifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("specifications"))
                .andExpect(jsonPath("$.title").value("Dynamic Query Builder Lab"))
                .andExpect(jsonPath("$.scenarios[0].id").value("and-filter"))
                .andExpect(jsonPath("$.scenarios[0].title").value("A simple AND filter becomes a Specification"))
                .andExpect(jsonPath("$.scenarios[0].kind").value("HAPPY"))
                .andExpect(jsonPath("$.scenarios[1].id").value("or-tree"))
                .andExpect(jsonPath("$.scenarios[1].title").value("A nested OR, AND and NOT tree is built recursively"))
                .andExpect(jsonPath("$.scenarios[2].id").value("rejected-field"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("The allowlist rejects internalCost before any SQL runs"))
                .andExpect(jsonPath("$.scenarios[2].kind").value("FIX"))
                .andExpect(jsonPath("$.scenarios[3].id").value("page-vs-slice"))
                .andExpect(jsonPath("$.scenarios[3].title").value("Page runs a count query, Slice does not"))
                .andExpect(jsonPath("$.scenarios[3].kind").value("COMPARE"))
                .andExpect(jsonPath("$.scenarios[4].id").value("explain"))
                .andExpect(jsonPath("$.scenarios[4].title")
                        .value("The same filter rendered to parameterized native SQL and EXPLAIN"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/specifications").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Dinamik Sorgu Oluşturucu Lab'ı"))
                .andExpect(
                        jsonPath("$.scenarios[0].title").value("Basit bir AND filtresi Specification değerine dönüşür"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("İç içe OR, AND ve NOT ağacı özyinelemeli olarak kurulur"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("Allowlist herhangi bir SQL çalışmadan internalCost alanını reddeder"))
                .andExpect(
                        jsonPath("$.scenarios[3].title").value("Page bir count sorgusu çalıştırır, Slice çalıştırmaz"))
                .andExpect(jsonPath("$.scenarios[4].title")
                        .value("Aynı filtre parametreli native SQL olarak üretilir ve EXPLAIN ile incelenir"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].id").value("database"))
                .andExpect(jsonPath("$.groups[9].modules[2].id").value("jpa-specifications"))
                .andExpect(jsonPath("$.groups[9].modules[2].title").value("Dynamic Specifications"))
                .andExpect(jsonPath("$.groups[9].modules[2].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[9].modules[2].laboratoryIds[0]").value("specifications"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[9].modules[2].title").value("Dinamik Specifications"));
    }

    /** Asserts the two OBSERVED notes of one experiment and returns the queries note. */
    private TraceEvent assertExperimentNotes(
            String session, String methodName, String slug, int expectedStatements, int expectedFacts) {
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
                .isEqualTo("Specification experiment " + slug + ": " + expectedStatements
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
        assertThat(checked.title())
                .isEqualTo("Checked " + expectedFacts + " specification facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(expectedFacts).allSatisfy(row -> {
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
