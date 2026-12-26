package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import java.util.regex.Pattern;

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
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult;
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Calculation;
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
class RateLimitLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/rate-limit/";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern BCRYPT_HASH = Pattern.compile("\"\\$2[ab]\\$");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @ParameterizedTest
    @CsvSource({"lockout, 7, 8", "token-bucket, 10, 14", "distributed, 10, 13", "user-enumeration, 2, 5"})
    void returnsAndTracesExactDecisions(String experiment, int matrixRows, int calculationsCount) throws Exception {
        String session = "rate-limit-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "rate-limit")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();

        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(BCRYPT_HASH.matcher(body).find()).isFalse();
        var result = MAPPER.readValue(body, RateLimitLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().columns()).containsExactly("expected allowed", "observed allowed", "match");
        assertThat(result.matrix().rows()).hasSize(matrixRows).allSatisfy(row -> {
            assertThat(row.cells())
                    .containsExactly(row.cells().getFirst(), row.cells().getFirst(), true);
        });
        assertThat(result.calculations()).hasSize(calculationsCount).allMatch(Calculation::exact);

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var trace = traceStore.events(traceId).orElseThrow();
        var notes = trace.stream()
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
        assertThat(notes.getLast().title()).contains("Checked " + calculationsCount, "(0 mismatches)");
        assertThat(BCRYPT_HASH.matcher(MAPPER.writeValueAsString(notes)).find()).isFalse();
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }
}
