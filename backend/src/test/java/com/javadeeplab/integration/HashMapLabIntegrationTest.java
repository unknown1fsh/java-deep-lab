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

/** CO-01 (#91): the HashMap internals lab runs without login and checks the SIMULATED model against a real HashMap. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class HashMapLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/collections/hashmap/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void theThirteenthKeyResizesTheTableAndSplitsTheChains() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "resize")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "hashmap-internals")
                        .header("X-Lab-Scenario", "resize-doubles-the-table"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("resize"))
                .andExpect(jsonPath("$.finalCapacity").value(32))
                .andExpect(jsonPath("$.size").value(13))
                .andExpect(jsonPath("$.resizes").value(1))
                .andExpect(jsonPath("$.calculations[0].expression").value("map.size()"))
                .andExpect(jsonPath("$.calculations[0].value").value("13"))
                .andExpect(jsonPath("$.calculations[1].value").value("0"))
                .andExpect(jsonPath("$.calculations[2].value").value("12"))
                .andExpect(jsonPath("$.calculations[2].exact").value(true));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        List<TraceEvent> puts = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("hashTable"))
                .toList();
        assertThat(puts).hasSize(13);
        assertThat(puts).allSatisfy(e -> assertThat(e.observationType()).isEqualTo(ObservationType.SIMULATED));
        TraceEvent last = puts.getLast();
        assertThat(last.title()).isEqualTo("Load factor exceeded: table resized from 16 to 32");
        @SuppressWarnings("unchecked")
        Map<String, Object> hashTable = (Map<String, Object>) last.data().get("hashTable");
        assertThat(hashTable.get("capacity")).isEqualTo(32);
        assertThat(hashTable.get("threshold")).isEqualTo(24);
        assertThat(hashTable.get("resized")).isEqualTo(true);
        assertThat(hashTable.get("previousCapacity")).isEqualTo(16);
        assertThat(hashTable.get("highlight")).isEqualTo(0);
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("calculations"))
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED);
                    assertThat(e.title()).isEqualTo("Checked 3 values on a real HashMap; 0 differ from the model");
                });
    }

    @Test
    void presizingAvoidsTheResize() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "presized")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "hashmap-internals")
                        .header("X-Lab-Scenario", "presize-the-map"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.finalCapacity").value(32))
                .andExpect(jsonPath("$.size").value(13))
                .andExpect(jsonPath("$.resizes").value(0))
                .andExpect(jsonPath("$.calculations[0].value").value("13"))
                .andExpect(jsonPath("$.calculations[1].value").value("0"))
                .andExpect(jsonPath("$.calculations[2].value").value("12"))
                .andExpect(jsonPath("$.calculations[2].exact").value(true));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        List<TraceEvent> puts = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("hashTable"))
                .toList();
        assertThat(puts).hasSize(13);
        assertThat(puts).allSatisfy(e -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> hashTable = (Map<String, Object>) e.data().get("hashTable");
            assertThat(hashTable.get("capacity")).isEqualTo(32);
            assertThat(hashTable.get("resized")).isEqualTo(false);
            assertThat(hashTable.get("previousCapacity")).isNull();
        });
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "bucket-list")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/hashmap-internals").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Bir anahtar nereye düşer"))
                .andExpect(jsonPath("$.scenarios[3].title").value("Düzeltme: map'i baştan boyutlandır"))
                .andExpect(jsonPath("$.visualizations[0]").value("bucket-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[1].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[1].laboratoryIds[0]").value("hashmap-internals"));
    }
}
