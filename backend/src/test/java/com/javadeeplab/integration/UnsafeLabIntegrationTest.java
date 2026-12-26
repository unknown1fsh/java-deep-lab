package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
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

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Calculation;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.ObjectMapper;

/** SEC-06 with the isolated unsafe-lab profile switched on. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test", "unsafe-lab"})
@Timeout(30)
class UnsafeLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/unsafe/";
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
    @CsvSource({"sqli, 4", "idor, 4", "mass-assignment, 4", "path-traversal, 4"})
    void unsafeVersionLeaksAndSafeVersionHolds(String experiment, int calculationsCount) throws Exception {
        String session = "unsafe-lab-" + UUID.randomUUID();
        String body = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "unsafe-lab")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);

        assertThat(body).doesNotContain("demo note", "demo secret");
        var result = MAPPER.readValue(body, UnsafeLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().rows()).hasSize(2);
        assertThat(result.matrix().rows().get(0).cells()).containsExactly(true, true, true);
        assertThat(result.matrix().rows().get(1).cells()).containsExactly(false, false, true);
        assertThat(result.calculations()).hasSize(calculationsCount).allMatch(Calculation::exact);

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var notes = traceStore.events(traceId).orElseThrow().stream()
                .filter(event -> event.data() != null
                        && (event.data().containsKey("matrix") || event.data().containsKey("calculations")))
                .toList();
        assertThat(notes).hasSize(2).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        assertThat(notes.getLast().title()).contains("Checked " + calculationsCount, "(0 mismatches)");
        assertThat(MAPPER.writeValueAsString(notes)).doesNotContain("demo note", "demo secret");
    }

    @Test
    void theLabIsInTheCatalogWhenTheProfileIsOn() throws Exception {
        String catalog = mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
        assertThat(catalog).contains("\"unsafe-lab\"");
        mvc.perform(get("/api/v1/laboratories/unsafe-lab")).andExpect(status().isOk());
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }
}
