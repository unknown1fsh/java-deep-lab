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

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** MJ-01 (#95): the stream pipeline lab runs without login and observes every lambda call it records. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class StreamLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/modern-java/stream/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void verticalOrderInterleavesCallsAndRecordsTheObservedPipeline() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "vertical-order")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "stream-pipeline")
                        .header("X-Lab-Scenario", "vertical-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("vertical-order"))
                .andExpect(jsonPath("$.pipelines[0].stages[0]").value("source"))
                .andExpect(jsonPath("$.pipelines[0].stages[1]").value("filter(n % 2 == 0)"))
                .andExpect(jsonPath("$.pipelines[0].stages[2]").value("map(n * 10)"))
                .andExpect(jsonPath("$.pipelines[0].stages[3]").value("toList()"))
                .andExpect(jsonPath("$.pipelines[0].calls[0].seq").value(1))
                .andExpect(jsonPath("$.pipelines[0].calls[0].outcome").value("DROPPED"))
                .andExpect(jsonPath("$.pipelines[0].calls[1].outcome").value("PASSED"))
                .andExpect(jsonPath("$.pipelines[0].calls[2].outcome").value("MAPPED"))
                .andExpect(jsonPath("$.pipelines[0].calls[2].value").value("20"))
                .andExpect(jsonPath("$.pipelines[0].calls[3].outcome").value("DROPPED"))
                .andExpect(jsonPath("$.pipelines[0].result").value("[20, 40, 60, 80]"))
                .andExpect(jsonPath("$.pipelines[0].totalCalls").value(12))
                .andExpect(jsonPath("$.pipelines[0].untouchedElements").value(0))
                .andExpect(jsonPath("$.calculations[0].expression").value("lambda calls"))
                .andExpect(jsonPath("$.calculations[0].value").value("12"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        List<TraceEvent> notes = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("pipeline"))
                .toList();
        assertThat(notes).hasSize(1);
        TraceEvent observed = notes.getFirst();
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.title()).isEqualTo("Stream pipeline: 12 call(s), 0 untouched element(s)");
        @SuppressWarnings("unchecked")
        Map<String, Object> pipeline = (Map<String, Object>) observed.data().get("pipeline");
        assertThat(pipeline)
                .containsOnlyKeys("stages", "elements", "calls", "result", "totalCalls", "untouchedElements");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calls = (List<Map<String, Object>>) pipeline.get("calls");
        assertThat(calls).hasSize(12);
        assertThat(calls.get(0))
                .containsEntry("seq", 1)
                .containsEntry("stageIndex", 1)
                .containsEntry("elementIndex", 0)
                .containsEntry("value", "1")
                .containsEntry("outcome", "DROPPED");
        assertThat(calls.get(2))
                .containsEntry("seq", 3)
                .containsEntry("stageIndex", 2)
                .containsEntry("elementIndex", 1)
                .containsEntry("value", "20")
                .containsEntry("outcome", "MAPPED");

        TraceEvent check = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
        assertThat(check.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(check.title()).isEqualTo("Checked 4 pipeline facts; 0 differ from the observed calls");
    }

    @Test
    void lazyNoTerminalRecordsZeroCalls() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "lazy-no-terminal")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "stream-pipeline")
                        .header("X-Lab-Scenario", "lazy-no-terminal"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pipelines[0].totalCalls").value(0))
                .andExpect(jsonPath("$.pipelines[0].calls").isEmpty())
                .andExpect(jsonPath("$.pipelines[0].untouchedElements").value(8))
                .andExpect(jsonPath("$.pipelines[0].elements.length()").value(8))
                .andExpect(jsonPath("$.pipelines[0].result").value(""))
                .andExpect(jsonPath("$.calculations[0].expression").value("lambda calls"))
                .andExpect(jsonPath("$.calculations[0].value").value("0"))
                .andExpect(jsonPath("$.calculations[0].expected").value("0"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true));
    }

    @Test
    void shortCircuitLimitLeavesFourElementsUntouchedAndFindFirstCountsDifferently() throws Exception {
        mvc.perform(get(BASE + "short-circuit-limit"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pipelines[0].untouchedElements").value(4))
                .andExpect(jsonPath("$.pipelines[0].result").value("[20, 40]"))
                .andExpect(jsonPath("$.pipelines[0].totalCalls").value(8));

        mvc.perform(get(BASE + "find-first-vs-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pipelines.length()").value(2))
                .andExpect(jsonPath("$.pipelines[0].result").value("4"))
                .andExpect(jsonPath("$.pipelines[0].untouchedElements").value(4))
                .andExpect(jsonPath("$.pipelines[0].calls[4].outcome").value("EMITTED"))
                .andExpect(jsonPath("$.pipelines[1].result").value("5"))
                .andExpect(jsonPath("$.pipelines[1].totalCalls").value(8))
                .andExpect(jsonPath("$.pipelines[1].untouchedElements").value(0));
    }

    @Test
    void sortedBarrierBuffersEverythingBeforeTheFirstMap() throws Exception {
        mvc.perform(get(BASE + "sorted-barrier"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pipelines[0].stages[1]").value("peek"))
                .andExpect(jsonPath("$.pipelines[0].stages[2]").value("sorted()"))
                .andExpect(jsonPath("$.pipelines[0].result").value("[10, 30, 40, 50, 80]"))
                .andExpect(jsonPath("$.pipelines[0].totalCalls").value(15))
                .andExpect(jsonPath("$.pipelines[0].calls[0].outcome").value("PASSED"))
                .andExpect(jsonPath("$.pipelines[0].calls[1].outcome").value("BUFFERED"))
                .andExpect(jsonPath("$.pipelines[0].calls[10].outcome").value("MAPPED"));
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "parallel-streams")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/stream-pipeline").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Terminal yoksa iş yok"))
                .andExpect(jsonPath("$.scenarios[2].title").value("limit(2) çekmeyi durdurur"))
                .andExpect(jsonPath("$.scenarios[4].title").value("findFirst() ve count()"))
                .andExpect(jsonPath("$.visualizations[0]").value("pipeline-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("calculation-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[2].id").value("modern-java"))
                .andExpect(jsonPath("$.groups[1].modules[2].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[2].laboratoryIds[0]").value("stream-pipeline"));
    }
}
