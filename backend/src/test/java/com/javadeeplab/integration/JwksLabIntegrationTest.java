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
import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Calculation;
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
class JwksLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/jwks/";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    // Nimbus compact JWTs start with a base64url JSON header. The signature of an unsigned JWT is empty.
    private static final Pattern COMPACT_JWT =
            Pattern.compile("eyJ[A-Za-z0-9_-]{8,}\\.[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]*");
    private static final Pattern PRIVATE_JWK_MEMBER = Pattern.compile("\"(?:d|p|q|dp|dq|qi|oth)\"\\s*:");
    // Catch unlabelled RSA private parameters too. The demo reports only short labels, decisions and counts.
    private static final Pattern ENCODED_KEY_MATERIAL = Pattern.compile("[A-Za-z0-9_-]{100,}");

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @ParameterizedTest
    @ValueSource(strings = {"public-key-set", "rotation", "jwks-cache", "algorithm-confusion"})
    void returnsAndTracesExactObservations(String experiment) throws Exception {
        String session = "jwks-rotation-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + experiment)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jwks-rotation")
                        .header("X-Lab-Scenario", experiment))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();

        String body = response.getContentAsString(StandardCharsets.UTF_8);
        assertNoSecrets(body);
        var result = MAPPER.readValue(body, JwksLabResult.class);
        assertThat(result.experiment()).isEqualTo(experiment);
        assertThat(result.matrix().rows()).isNotEmpty();
        assertThat(result.calculations()).isNotEmpty().allMatch(Calculation::exact);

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
        assertNoSecrets(MAPPER.writeValueAsString(trace));
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }

    private static void assertNoSecrets(String json) {
        assertThat(COMPACT_JWT.matcher(json).find()).as("compact JWT").isFalse();
        assertThat(PRIVATE_JWK_MEMBER.matcher(json).find())
                .as("private JWK field")
                .isFalse();
        assertThat(ENCODED_KEY_MATERIAL.matcher(json).find())
                .as("encoded key material")
                .isFalse();
    }
}
