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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;
import com.jayway.jsonpath.JsonPath;

/** SC-01 (#106): the bean dependency graph lab runs without login and records OBSERVED notes for real contexts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class BeanGraphLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/spring-core/beans/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void applicationGraphReadsTheRealContextWithoutIdentityOrSecurityAndShowsTheRaceEdge() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "application-graph")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "bean-graph")
                        .header("X-Lab-Scenario", "application-graph"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("application-graph"))
                .andExpect(jsonPath("$.beanGraph.nodes").isArray())
                .andExpect(jsonPath("$.beanGraph.edges").isArray())
                .andExpect(jsonPath("$.beanGraph.truncated").isBoolean())
                .andExpect(jsonPath("$.calculations").isArray())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        List<Map<String, Object>> nodes = JsonPath.read(body, "$.beanGraph.nodes");
        List<Map<String, Object>> edges = JsonPath.read(body, "$.beanGraph.edges");
        int nodeCount = JsonPath.read(body, "$.beanGraph.nodeCount");
        int edgeCount = JsonPath.read(body, "$.beanGraph.edgeCount");
        assertThat(nodeCount).isEqualTo(nodes.size()).isPositive();
        assertThat(edgeCount).isEqualTo(edges.size()).isPositive();

        assertThat(nodes)
                .noneMatch(node -> containsSensitiveWord((String) node.get("id"))
                        || containsSensitiveWord((String) node.get("label")));

        String controllerId = nodes.stream()
                .filter(node -> "RaceController".equals(node.get("label")))
                .map(node -> (String) node.get("id"))
                .findFirst()
                .orElseThrow();
        String serviceId = nodes.stream()
                .filter(node -> "RaceServiceImpl".equals(node.get("label")))
                .map(node -> (String) node.get("id"))
                .findFirst()
                .orElseThrow();
        assertThat(edges).anyMatch(edge -> controllerId.equals(edge.get("from")) && serviceId.equals(edge.get("to")));

        List<TraceEvent> events = graphEvents(session);
        TraceEvent graphNote = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("beanGraph"))
                .findFirst()
                .orElseThrow();
        assertThat(graphNote.observationType()).isEqualTo(ObservationType.OBSERVED);
        @SuppressWarnings("unchecked")
        Map<String, Object> observedGraph =
                (Map<String, Object>) graphNote.data().get("beanGraph");
        assertThat(observedGraph).containsOnlyKeys("nodes", "edges", "nodeCount", "edgeCount", "truncated");
        assertThat(observedGraph).containsEntry("nodeCount", nodeCount).containsEntry("edgeCount", edgeCount);

        TraceEvent checked = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows =
                (List<Map<String, Object>>) checked.data().get("calculations");
        assertThat(rows)
                .filteredOn(row -> "RaceController depends on RaceService".equals(row.get("expression")))
                .singleElement()
                .satisfies(row -> {
                    assertThat(row).containsEntry("type", "Boolean");
                    assertThat(row).containsEntry("value", "true");
                    assertThat(row).containsEntry("expected", "true");
                    assertThat(row).containsEntry("exact", true);
                });
        assertThat(rows)
                .filteredOn(row -> "identity or security nodes in the graph".equals(row.get("expression")))
                .singleElement()
                .satisfies(row -> assertThat(row).containsEntry("value", "0").containsEntry("exact", true));
    }

    @Test
    void beanScopesObservesSingletonPrototypeAndFrozenPrototypeInAChildContext() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "bean-scopes")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "bean-graph")
                        .header("X-Lab-Scenario", "bean-scopes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("bean-scopes"))
                .andExpect(jsonPath("$.beanGraph.nodeCount").value(4))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(jsonPath("$.calculations[0].value").value("true"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].value").value("false"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true))
                .andExpect(jsonPath("$.calculations[2].value").value("true"))
                .andExpect(jsonPath("$.calculations[2].exact").value(true))
                .andExpect(jsonPath("$.calculations[3].value").value("false"))
                .andExpect(jsonPath("$.calculations[3].exact").value(true));

        List<TraceEvent> events = graphEvents(session);
        assertThat(events)
                .anyMatch(e -> e.data() != null && e.data().containsKey("beanGraph"))
                .anyMatch(e -> e.data() != null && e.data().containsKey("calculations"));
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("beanGraph"))
                .allSatisfy(e -> assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED));
    }

    @Test
    void circularDependencyCatchesTheConstructorCycleAndLazyBreaksIt() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "circular-dependency")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "bean-graph")
                        .header("X-Lab-Scenario", "circular-dependency"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("circular-dependency"))
                .andExpect(jsonPath("$.beanGraph.nodeCount").value(2))
                .andExpect(jsonPath("$.beanGraph.edgeCount").value(2))
                .andExpect(jsonPath("$.calculations[0].expression").value("constructor cycle fails"))
                .andExpect(jsonPath("$.calculations[0].type").value("String"))
                .andExpect(jsonPath("$.calculations[0].value").value("BeanCurrentlyInCreationException"))
                .andExpect(jsonPath("$.calculations[0].expected").value("BeanCurrentlyInCreationException"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].value").value("true"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true));

        List<TraceEvent> events = graphEvents(session);
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("calculations"))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED);
                    @SuppressWarnings("unchecked")
                    List<Map<String, Object>> rows =
                            (List<Map<String, Object>>) e.data().get("calculations");
                    assertThat(rows.getFirst()).containsEntry("value", "BeanCurrentlyInCreationException");
                });
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "autowired-field")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/bean-graph"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("bean-graph"))
                .andExpect(jsonPath("$.scenarios[0].title").value("The real application context as a graph"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Singleton, prototype and the frozen prototype"))
                .andExpect(jsonPath("$.scenarios[2].title").value("A constructor cycle cannot start"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("bean-graph"))
                .andExpect(jsonPath("$.visualizations[1]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/bean-graph").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Bean Bağımlılık Grafiği Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Gerçek uygulama bağlamı bir grafik olarak"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Singleton, prototype ve donmuş prototype"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Kurucu döngüsü başlayamaz"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[2].id").value("spring"))
                .andExpect(jsonPath("$.groups[2].modules[0].id").value("spring-core"))
                .andExpect(jsonPath("$.groups[2].modules[0].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[0]").value("bean-graph"));
    }

    private static boolean containsSensitiveWord(String value) {
        if (value == null) {
            return false;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        return lower.contains("security") || lower.contains("identity");
    }

    private List<TraceEvent> graphEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("beanGraph") || e.data().containsKey("calculations")))
                .toList();
    }
}
