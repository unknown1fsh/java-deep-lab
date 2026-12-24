package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** CO-02 (#93): the ArrayList capacity lab runs without login and checks the SIMULATED model against a real list. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class ArrayListLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/collections/arraylist/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void defaultGrowthReachesCapacity109AndCopies202Elements() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "default-growth")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "arraylist-capacity")
                        .header("X-Lab-Scenario", "default-growth"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("default-growth"))
                .andExpect(jsonPath("$.capacity").value(109))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.growths").value(7))
                .andExpect(jsonPath("$.copiedElements").value(202))
                .andExpect(jsonPath("$.calculations[0].expression").value("list.size()"))
                .andExpect(jsonPath("$.calculations[0].value").value("100"))
                .andExpect(jsonPath("$.calculations[1].value").value("99"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        List<TraceEvent> notes = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
        assertThat(notes).hasSize(2);
        assertThat(notes.getFirst().observationType()).isEqualTo(ObservationType.SIMULATED);
        assertThat(notes.getFirst().title())
                .isEqualTo("Modelled capacity: 7 array allocation(s) and 202 copied elements");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> modelled =
                (List<Map<String, Object>>) notes.getFirst().data().get("calculations");
        assertThat(modelled).hasSize(10);
        assertThat(modelled.get(1).get("expression")).isEqualTo("add #11");
        assertThat(modelled.get(1).get("value")).isEqualTo("10 → 15 (copied 10)");
        assertThat(modelled.get(1).get("expected")).isNull();
        assertThat(modelled.get(9).get("value")).isEqualTo("202");
        assertThat(modelled.get(9).get("exact")).isEqualTo(true);

        TraceEvent check = notes.getLast();
        assertThat(check.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(check.title()).isEqualTo("Checked 2 values on a real ArrayList; 0 differ from the model");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> checked =
                (List<Map<String, Object>>) check.data().get("calculations");
        assertThat(checked).extracting(line -> line.get("value")).containsExactly("100", "99");
        assertThat(checked).extracting(line -> line.get("exact")).containsOnly(true);
    }

    @Test
    void presizingAvoidsEveryAllocation() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "presized")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "arraylist-capacity")
                        .header("X-Lab-Scenario", "give-it-a-capacity"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacity").value(100))
                .andExpect(jsonPath("$.size").value(100))
                .andExpect(jsonPath("$.growths").value(0))
                .andExpect(jsonPath("$.copiedElements").value(0))
                .andExpect(jsonPath("$.calculations[0].value").value("100"))
                .andExpect(jsonPath("$.calculations[1].value").value("99"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true));
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "linked-list")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/arraylist-capacity").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Varsayılan büyüme: 10, sonra 1.5×"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Düzeltme: kapasitesini baştan ver"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[1].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[1].laboratoryIds[0]").value("hashmap-internals"))
                .andExpect(jsonPath("$.groups[1].modules[1].laboratoryIds[1]").value("arraylist-capacity"));
    }
}
