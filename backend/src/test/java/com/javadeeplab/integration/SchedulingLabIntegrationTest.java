package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Calculation;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Row;
import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
@Timeout(30)
class SchedulingLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/scheduling/";
    private static final String LAB_ID = "scheduler-control-center";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @ParameterizedTest
    @CsvSource({
        "registry, Registered jobs",
        "cron, Next cron runs",
        "rate-vs-delay, Next periodic runs",
        "thread-pool, Second job start",
        "failure, Runs after a failure",
        "single-runner, Advisory lock decisions"
    })
    void returnsAndTracesExactObservations(String experiment, String title) throws Exception {
        String session = LAB_ID + "-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", LAB_ID)
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();

        var result = MAPPER.readValue(response.getContentAsString(StandardCharsets.UTF_8), SchedulingLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().title()).isEqualTo(title);
        assertThat(result.matrix().rows())
                .isNotEmpty()
                .allSatisfy(row ->
                        assertThat(row.cells()).hasSameSizeAs(result.matrix().columns()));
        assertThat(result.calculations())
                .allMatch(Calculation::exact)
                .extracting(Calculation::value)
                .containsExactlyElementsOf(expectedValues(experiment));
        if (experiment.equals("registry")) {
            assertThat(result.matrix().columns()).containsExactly("Fixed delay", "Fixed rate", "Cron");
            assertThat(result.matrix().rows())
                    .contains(
                            new Row("TraceStore.evictExpired", List.of(true, false, false)),
                            new Row("TraceStreamService.heartbeat", List.of(true, false, false)),
                            new Row("StepperServiceImpl.expireIdleRuns", List.of(true, false, false)));
        }

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var notes = traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.data() != null
                        && (event.data().containsKey("matrix") || event.data().containsKey("calculations")))
                .toList();
        assertThat(notes).hasSize(2).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        JsonNode matrix = MAPPER.valueToTree(notes.getFirst().data().get("matrix"));
        JsonNode calculations = MAPPER.valueToTree(notes.getLast().data().get("calculations"));
        assertThat(matrix).isEqualTo(MAPPER.valueToTree(result.matrix()));
        assertThat(calculations).isEqualTo(MAPPER.valueToTree(result.calculations()));
        assertThat(Thread.getAllStackTraces().keySet())
                .noneMatch(thread -> thread.isAlive() && thread.getName().startsWith("sch01-lab-"));
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }

    @Test
    void publishesAvailableModuleAndTurkishLab() throws Exception {
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[5].modules[0].id").value("scheduling"))
                .andExpect(jsonPath("$.groups[5].modules[0].status").value("AVAILABLE"))
                .andExpect(jsonPath("$.groups[5].modules[0].laboratoryIds[0]").value(LAB_ID))
                .andExpect(jsonPath("$.groups[5].modules[0].title").value("Görev Zamanlama"));
        mvc.perform(get("/api/v1/laboratories/" + LAB_ID).param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Görev Zamanlama Merkezi"))
                .andExpect(jsonPath("$.scenarios.length()").value(6));
        mvc.perform(get(BASE + "cron").param("lang", "tr").header("X-Lab-Session", LAB_ID + "-" + UUID.randomUUID()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.matrix.title").value("Sonraki cron çalışmaları"));
    }

    private static List<String> expectedValues(String experiment) {
        return switch (experiment) {
            case "registry" -> List.of("FixedDelayTask", "FixedDelayTask", "FixedDelayTask");
            case "cron" ->
                List.of(
                        "2026-03-30T09:00Z",
                        "2026-03-31T09:00Z",
                        "2026-03-30T02:30+02:00[Europe/Berlin]",
                        "2026-03-31T02:30+02:00[Europe/Berlin]",
                        "2026-10-25T02:30+02:00[Europe/Berlin]",
                        "2026-10-25T02:30+01:00[Europe/Berlin]",
                        "2026-10-26T02:30+01:00[Europe/Berlin]",
                        "2026-03-29T02:30Z",
                        "2026-03-30T02:30Z",
                        "2026-10-25T02:30Z",
                        "2026-10-26T02:30Z");
            case "rate-vs-delay" -> List.of("2", "5", "4", "10", "6", "15");
            case "thread-pool" -> List.of("false", "true", "true", "false");
            case "failure" -> List.of("true", "false", "1", "true");
            case "single-runner" -> List.of("true", "false", "true", "1");
            default -> throw new AssertionError(experiment);
        };
    }
}
