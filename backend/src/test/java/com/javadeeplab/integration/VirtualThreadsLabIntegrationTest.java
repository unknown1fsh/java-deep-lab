package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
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
import org.springframework.test.web.servlet.MvcResult;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;
import com.jayway.jsonpath.JsonPath;

/** CC-02 (#103): the virtual vs platform threads lab runs real threads without login and records OBSERVED notes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class VirtualThreadsLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/concurrency/virtual/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void blockingTasksReportsBothWallTimesAndTheTheoreticalMinimum() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "blocking-tasks")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "virtual-threads")
                        .header("X-Lab-Scenario", "blocking-tasks"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("blocking-tasks"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(jsonPath("$.calculations[0].expression").value("virtual threads wall time"))
                .andExpect(jsonPath("$.calculations[0].type").value("String"))
                .andExpect(jsonPath("$.calculations[0].expected").isEmpty())
                .andExpect(jsonPath("$.calculations[0].exact").isEmpty())
                .andExpect(jsonPath("$.calculations[1].expression").value("platform pool (100 threads) wall time"))
                .andExpect(jsonPath("$.calculations[2].expression").value("speedup factor (platform / virtual)"))
                .andExpect(jsonPath("$.calculations[2].type").value("Double"))
                .andExpect(jsonPath("$.calculations[3].expression")
                        .value("theoretical platform minimum (ceil(2000 / 100) x 50 ms)"))
                .andExpect(jsonPath("$.calculations[3].value").value("1000 ms"))
                .andExpect(jsonPath("$.calculations[4].expression").value("virtual faster than half the platform time"))
                .andExpect(jsonPath("$.calculations[4].value").value("true"))
                .andExpect(jsonPath("$.calculations[4].expected").value("true"))
                .andExpect(jsonPath("$.calculations[4].exact").value(true))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        long virtualMs = millis(JsonPath.read(body, "$.calculations[0].value"));
        long platformMs = millis(JsonPath.read(body, "$.calculations[1].value"));
        assertThat(virtualMs).isLessThan(platformMs);
        assertThat(platformMs).isGreaterThanOrEqualTo(1_000);

        List<TraceEvent> events = notes(session);
        assertThat(events).hasSize(1);
        TraceEvent note = events.getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.title()).contains("2 000 x 50 ms sleeps").contains(String.valueOf(platformMs) + " ms");
        assertThat(note.explanation()).isNotNull().contains("System.nanoTime()");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) note.data().get("calculations");
        assertThat(rows)
                .hasSize(5)
                .allSatisfy(
                        row -> assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact"));
        assertThat(rows.getFirst()).containsEntry("type", "String").containsEntry("value", virtualMs + " ms");
    }

    @Test
    void carrierThreadsAreAllVirtualAndShareFewerCarriersThanProcessors() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "carrier-threads")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "virtual-threads")
                        .header("X-Lab-Scenario", "carrier-threads"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("carrier-threads"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(jsonPath("$.calculations[0].expression").value("all threads isVirtual()"))
                .andExpect(jsonPath("$.calculations[0].type").value("Boolean"))
                .andExpect(jsonPath("$.calculations[0].value").value("true"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].expression").value("distinct carrier threads"))
                .andExpect(jsonPath("$.calculations[1].type").value("Integer"))
                .andExpect(jsonPath("$.calculations[2].expression").value("available processors"))
                .andExpect(jsonPath("$.calculations[3].expression").value("1 <= carriers <= processors"))
                .andExpect(jsonPath("$.calculations[3].value").value("true"))
                .andExpect(jsonPath("$.calculations[3].exact").value(true))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        int carriers = Integer.parseInt(JsonPath.read(body, "$.calculations[1].value"));
        int processors = Integer.parseInt(JsonPath.read(body, "$.calculations[2].value"));
        assertThat(processors).isEqualTo(Runtime.getRuntime().availableProcessors());
        assertThat(carriers).isBetween(1, processors);

        TraceEvent note = notes(session).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.title()).contains("200 virtual threads").contains(String.valueOf(carriers));
        assertThat(note.explanation()).isNotNull().contains("carrier");
    }

    @Test
    void cpuBoundReportsBothTimesWithAnInformationalRatio() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "cpu-bound")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "virtual-threads")
                        .header("X-Lab-Scenario", "cpu-bound"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("cpu-bound"))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(jsonPath("$.calculations[0].expression").value("virtual threads wall time"))
                .andExpect(jsonPath("$.calculations[1].expression")
                        .value("platform pool (" + Runtime.getRuntime().availableProcessors() + " threads) wall time"))
                .andExpect(jsonPath("$.calculations[2].expression")
                        .value("virtual / platform time ratio (virtual threads do not make CPU work faster)"))
                .andExpect(jsonPath("$.calculations[2].type").value("Double"))
                .andExpect(jsonPath("$.calculations[2].expected").isEmpty())
                .andExpect(jsonPath("$.calculations[2].exact").isEmpty())
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.calculations[0].value")).endsWith(" ms");
        assertThat((String) JsonPath.read(body, "$.calculations[1].value")).endsWith(" ms");
        TraceEvent note = notes(session).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.title()).contains("CPU-bound work");
        assertThat(note.explanation()).isNotNull().contains("do not make CPU work faster");
    }

    @Test
    void synchronizedPinningReportsTheJavaFeatureVersionAndJep491() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        int feature = Runtime.version().feature();
        boolean jep491 = feature >= 24;
        MvcResult result = mvc.perform(get(BASE + "synchronized-pinning")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "virtual-threads")
                        .header("X-Lab-Scenario", "synchronized-pinning"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("synchronized-pinning"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(jsonPath("$.calculations[0].expression").value("java feature version"))
                .andExpect(jsonPath("$.calculations[0].value").value(String.valueOf(feature)))
                .andExpect(jsonPath("$.calculations[1].expression").value("virtual threads (4 x processors)"))
                .andExpect(jsonPath("$.calculations[1].value")
                        .value(String.valueOf(Runtime.getRuntime().availableProcessors() * 4)))
                .andExpect(jsonPath("$.calculations[2].expression").value("synchronized sleep wall time"))
                .andExpect(jsonPath("$.calculations[2].expected").isEmpty())
                .andExpect(jsonPath("$.calculations[2].exact").isEmpty())
                .andExpect(jsonPath("$.calculations[3].expression").value("JEP 491 present (Java 24+)"))
                .andExpect(jsonPath("$.calculations[3].value").value(String.valueOf(jep491)))
                .andExpect(jsonPath("$.calculations[3].expected").value(String.valueOf(jep491)))
                .andExpect(jsonPath("$.calculations[3].exact").value(true))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        assertThat((String) JsonPath.read(body, "$.calculations[2].value")).endsWith(" ms");
        TraceEvent note = notes(session).getFirst();
        assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(note.title()).startsWith("Java " + feature + ":");
        assertThat(note.explanation()).isNotNull().contains("JEP 491");
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "deadlock")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/virtual-threads").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("virtual-threads"))
                .andExpect(jsonPath("$.title").value("Sanal ve Platform İş Parçacıkları Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title")
                        .value("Uyuyan 2 000 görev sanal iş parçacıklarında çok daha hızlı biter"))
                .andExpect(jsonPath("$.scenarios[1].title")
                        .value("200 sanal iş parçacığı birkaç taşıyıcı platform iş parçacığını paylaşır"))
                .andExpect(
                        jsonPath("$.scenarios[2].title").value("Sanal iş parçacıkları CPU'ya bağlı işi hızlandırmaz"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("synchronized içinde uyumak JDK 21–23'te taşıyıcıyı sabitler"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[2]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[3]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[4].id").value("concurrency"))
                .andExpect(jsonPath("$.groups[1].modules[4].laboratoryIds[0]").value("race-condition"))
                .andExpect(jsonPath("$.groups[1].modules[4].laboratoryIds[1]").value("virtual-threads"));
    }

    private static long millis(String value) {
        assertThat(value).endsWith(" ms");
        return Long.parseLong(value.substring(0, value.length() - 3));
    }

    private List<TraceEvent> notes(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                // The trace also holds the HTTP, security and controller events; keep the lab's own note.
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
    }
}
