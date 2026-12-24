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

/** CC-01 (#101): the thread timeline and race condition lab runs real threads without login and records OBSERVED notes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class RaceLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/concurrency/race/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void lostUpdateReadsBeforeWritesAndRecordsTheTimelineAndCalculations() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "lost-update")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "race-condition")
                        .header("X-Lab-Scenario", "lost-update"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("lost-update"))
                .andExpect(jsonPath("$.threads.lanes[0].name").value("worker-A"))
                .andExpect(jsonPath("$.threads.lanes[1].name").value("worker-B"))
                .andExpect(jsonPath("$.threads.steps.length()").value(10))
                .andExpect(jsonPath("$.threads.expected").value("2"))
                .andExpect(jsonPath("$.threads.actual").value("1"))
                .andExpect(jsonPath("$.threads.lostUpdates").value(1))
                .andExpect(jsonPath("$.calculations.length()").value(3))
                .andExpect(jsonPath("$.calculations[0].expression").value("expected counter"))
                .andExpect(jsonPath("$.calculations[0].type").value("Integer"))
                .andExpect(jsonPath("$.calculations[0].value").value("2"))
                .andExpect(jsonPath("$.calculations[0].expected").value("2"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].expression").value("actual counter"))
                .andExpect(jsonPath("$.calculations[1].value").value("1"))
                .andExpect(jsonPath("$.calculations[1].expected").value("2"))
                .andExpect(jsonPath("$.calculations[1].exact").value(false))
                .andExpect(jsonPath("$.calculations[2].expression").value("lost updates"))
                .andExpect(jsonPath("$.calculations[2].value").value("1"))
                .andExpect(jsonPath("$.calculations[2].expected").value("0"))
                .andExpect(jsonPath("$.calculations[2].exact").value(false));

        List<TraceEvent> events = notes(session);
        TraceEvent timeline = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("threads"))
                .findFirst()
                .orElseThrow();
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.title()).isEqualTo("Lost update: expected 2, observed 1, lost updates 1");
        assertThat(timeline.explanation())
                .isNotNull()
                .contains("read-modify-write")
                .contains("CyclicBarrier");
        @SuppressWarnings("unchecked")
        Map<String, Object> threads = (Map<String, Object>) timeline.data().get("threads");
        assertThat(threads).containsOnlyKeys("lanes", "steps", "expected", "actual", "lostUpdates");
        assertThat(threads)
                .containsEntry("expected", "2")
                .containsEntry("actual", "1")
                .containsEntry("lostUpdates", 1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> steps = (List<Map<String, Object>>) threads.get("steps");
        assertThat(steps).hasSize(10);
        assertThat(steps.getFirst())
                .containsOnlyKeys("seq", "lane", "action", "value", "note")
                .containsEntry("seq", 1)
                .containsEntry("action", "START");
        // Which thread the scheduler starts first is not fixed; only the order around the barrier is.
        assertThat(steps.getFirst().get("lane")).isIn("worker-A", "worker-B");
        int lastRead = steps.stream()
                .filter(step -> step.get("action").equals("READ"))
                .mapToInt(step -> (Integer) step.get("seq"))
                .max()
                .orElseThrow();
        int firstWrite = steps.stream()
                .filter(step -> step.get("action").equals("WRITE"))
                .mapToInt(step -> (Integer) step.get("seq"))
                .min()
                .orElseThrow();
        assertThat(lastRead).isLessThan(firstWrite);

        TraceEvent checked = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.title()).isEqualTo("Checked 3 counter facts; 2 differ from the observed threads");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows =
                (List<Map<String, Object>>) checked.data().get("calculations");
        assertThat(rows).hasSize(3);
        assertThat(rows.getFirst())
                .containsOnlyKeys("expression", "type", "value", "expected", "exact")
                .containsEntry("type", "Integer")
                .containsEntry("value", "2");
    }

    @Test
    void synchronizedFixRecordsLockReadWriteUnlockAndCountsBothIncrements() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "synchronized-fix")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "race-condition")
                        .header("X-Lab-Scenario", "synchronized-fix"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("synchronized-fix"))
                .andExpect(jsonPath("$.threads.expected").value("2"))
                .andExpect(jsonPath("$.threads.actual").value("2"))
                .andExpect(jsonPath("$.threads.lostUpdates").value(0))
                .andExpect(jsonPath("$.calculations[1].value").value("2"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true))
                .andReturn();

        List<String> actions = JsonPath.read(result.getResponse().getContentAsString(), "$.threads.steps[*].action");
        assertThat(actions).contains("LOCK", "UNLOCK", "READ", "WRITE");
        assertThat(actions).doesNotContain("CAS");
        TraceEvent timeline = notes(session).stream()
                .filter(e -> e.data() != null && e.data().containsKey("threads"))
                .findFirst()
                .orElseThrow();
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.title()).contains("synchronized lock: expected 2, observed 2, lost updates 0");
    }

    @Test
    void atomicFixRecordsCasStepsAndCountsBothIncrements() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        MvcResult result = mvc.perform(get(BASE + "atomic-fix")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "race-condition")
                        .header("X-Lab-Scenario", "atomic-fix"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("atomic-fix"))
                .andExpect(jsonPath("$.threads.expected").value("2"))
                .andExpect(jsonPath("$.threads.actual").value("2"))
                .andExpect(jsonPath("$.threads.lostUpdates").value(0))
                .andExpect(jsonPath("$.calculations[2].value").value("0"))
                .andExpect(jsonPath("$.calculations[2].exact").value(true))
                .andReturn();

        List<String> actions = JsonPath.read(result.getResponse().getContentAsString(), "$.threads.steps[*].action");
        assertThat(actions).contains("CAS");
        assertThat(actions).doesNotContain("LOCK", "UNLOCK");
        List<String> casValues =
                JsonPath.read(result.getResponse().getContentAsString(), "$.threads.steps[?(@.action == 'CAS')].value");
        assertThat(casValues).containsExactlyInAnyOrder("1", "2");
        TraceEvent timeline = notes(session).stream()
                .filter(e -> e.data() != null && e.data().containsKey("threads"))
                .findFirst()
                .orElseThrow();
        assertThat(timeline.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(timeline.title()).contains("AtomicInteger CAS: expected 2, observed 2, lost updates 0");
    }

    @Test
    void unsynchronizedLoopReportsAtMost40000AndExactOnlyWhenItMatches() throws Exception {
        MvcResult result = mvc.perform(get(BASE + "unsynchronized-loop"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("unsynchronized-loop"))
                .andExpect(jsonPath("$.threads.lanes.length()").value(4))
                .andExpect(jsonPath("$.threads.lanes[3].name").value("worker-D"))
                .andExpect(jsonPath("$.threads.steps.length()").value(8))
                .andExpect(jsonPath("$.threads.expected").value("40000"))
                .andExpect(jsonPath("$.calculations[0].value").value("40000"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andReturn();

        String body = result.getResponse().getContentAsString();
        int actual = Integer.parseInt(JsonPath.read(body, "$.threads.actual"));
        int lostUpdates = JsonPath.read(body, "$.threads.lostUpdates");
        assertThat(actual).isBetween(0, 40_000);
        assertThat(lostUpdates).isEqualTo(40_000 - actual);
        assertThat((String) JsonPath.read(body, "$.calculations[1].value")).isEqualTo(String.valueOf(actual));
        assertThat((String) JsonPath.read(body, "$.calculations[1].expected")).isEqualTo("40000");
        assertThat((Boolean) JsonPath.read(body, "$.calculations[1].exact")).isEqualTo(actual == 40_000);
        assertThat((String) JsonPath.read(body, "$.calculations[2].value")).isEqualTo(String.valueOf(lostUpdates));
        assertThat((Boolean) JsonPath.read(body, "$.calculations[2].exact")).isEqualTo(lostUpdates == 0);
        List<String> actions = JsonPath.read(body, "$.threads.steps[*].action");
        assertThat(actions).containsOnly("START", "END");
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "deadlock")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/race-condition").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("race-condition"))
                .andExpect(jsonPath("$.scenarios[0].title").value("İki iş parçacığı da biri yazmadan önce 0 okur"))
                .andExpect(jsonPath("$.scenarios[1].title").value("synchronized okuma ve yazmayı tek adım yapar"))
                .andExpect(jsonPath("$.scenarios[2].title")
                        .value("AtomicInteger incrementAndGet hiçbir güncellemeyi kaybetmez"))
                .andExpect(jsonPath("$.scenarios[3].title")
                        .value("Dört iş parçacığı 40 000 artırmanın öngörülemeyen bir kısmını kaybeder"))
                .andExpect(jsonPath("$.visualizations[0]").value("thread-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("calculation-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[4].id").value("concurrency"))
                .andExpect(jsonPath("$.groups[1].modules[4].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[4].laboratoryIds[0]").value("race-condition"));
    }

    private List<TraceEvent> notes(String session) {
        return traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
    }
}
