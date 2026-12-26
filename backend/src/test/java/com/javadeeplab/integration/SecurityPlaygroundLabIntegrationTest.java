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
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Calculation;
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
class SecurityPlaygroundLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/playground/";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // Nimbus compact JWTs start with a base64url JSON header. The signature of an unsigned JWT is empty.
    private static final Pattern COMPACT_JWT =
            Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @ParameterizedTest
    @ValueSource(strings = {"jwt", "password", "url-matching", "cors-csrf"})
    void returnsAndTracesFiveExactDecisions(String experiment) throws Exception {
        String session = "security-playground-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "security-playground")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();

        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertThat(COMPACT_JWT.matcher(body).find()).isFalse();
        var result = MAPPER.readValue(body, SecurityPlaygroundLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().columns()).containsExactly("expected", "observed", "match");
        assertThat(result.matrix().rows()).hasSize(5).allSatisfy(row -> {
            assertThat(row.cells())
                    .containsExactly(row.cells().getFirst(), row.cells().getFirst(), true);
        });
        assertThat(result.calculations()).hasSize(5).allMatch(Calculation::exact);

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
        assertThat(COMPACT_JWT.matcher(MAPPER.writeValueAsString(notes)).find()).isFalse();
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }
}
