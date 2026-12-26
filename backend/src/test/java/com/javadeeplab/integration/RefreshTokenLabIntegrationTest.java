package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult;
import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult.Calculation;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenLabServiceImpl;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
@Timeout(30)
class RefreshTokenLabIntegrationTest {
    private static final String BASE = "/api/v1/labs/security/refresh-token/";
    private static final String LAB = "/api/v1/laboratories/refresh-token";
    private static final Pattern FULL_TOKEN = Pattern.compile("(?<![A-Za-z0-9_-])[A-Za-z0-9_-]{43}(?![A-Za-z0-9_-])");
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void rotationKeepsOneActiveTokenAndStoresDigests() throws Exception {
        assertExperiment(
                "rotation",
                3,
                List.of(
                        fact("first rotation outcome", "ROTATED_OK"),
                        fact("second rotation outcome", "ROTATED_OK"),
                        fact("family rows", 3),
                        fact("T1 status", "ROTATED"),
                        fact("T2 status", "ROTATED"),
                        fact("T3 status", "ACTIVE"),
                        fact("parent chain T3 to T2 to T1", true),
                        fact("stored T1 hash matches SHA-256", true),
                        fact("stored T1 hash differs from raw token", true)));
    }

    @Test
    void replayRevokesTheWholeFamilyAndBlocksTheChild() throws Exception {
        assertExperiment(
                "reuse-detection",
                2,
                List.of(
                        fact("replay outcome", "REUSE_DETECTED"),
                        fact("revoked rows updated", 2),
                        fact("T1 status", "REVOKED"),
                        fact("T2 status", "REVOKED"),
                        fact("child rotation outcome", "REVOKED"),
                        fact("new rows after child rotation", 0),
                        fact("family rows", 2)));
    }

    @Test
    void expiredTokenRemainsActiveAndHasNoChild() throws Exception {
        assertExperiment(
                "expired",
                1,
                List.of(fact("rotation outcome", "EXPIRED"), fact("family rows", 1), fact("T1 status", "ACTIVE")));
    }

    @Test
    void concurrentUpdateWaitsAndLosesWithoutRevokingTheWinner() throws Exception {
        var trace = assertExperiment(
                "concurrent-rotation",
                2,
                List.of(
                        fact("C blocked on B before commit", true),
                        fact("B updated rows", 1),
                        fact("C updated rows", 0),
                        fact("B outcome", "ROTATED_OK"),
                        fact("C outcome", "CONCURRENT_LOSER"),
                        fact("T2 status after the race", "ACTIVE")));
        assertThat(trace.stream()
                        .filter(event -> event.eventType() == EventType.SQL)
                        .map(TraceEvent::sqlStatement)
                        .filter(sql ->
                                sql != null && sql.startsWith("UPDATE lab_sec_refresh_token SET status='ROTATED'")))
                .hasSize(2);
    }

    @Test
    void resolvesCatalogAndLabTranslations() throws Exception {
        mvc.perform(get(LAB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios.length()").value(4))
                .andExpect(
                        jsonPath("$.scenarios[1].title")
                                .value(
                                        "reuse-detection: replaying an already rotated refresh token revokes the whole token family"))
                .andExpect(jsonPath("$.visualizations.length()").value(5))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("sql-console"))
                .andExpect(jsonPath("$.visualizations[2]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[3]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[4]").value("mentor"));
        mvc.perform(get(LAB).param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Refresh Token Rotasyonu Labı"));
        mvc.perform(get("/api/v1/laboratories/catalog").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[4].id").value("security"))
                .andExpect(jsonPath("$.groups[4].modules[0].id").value("security"))
                .andExpect(jsonPath("$.groups[4].modules[1].id").value("sec-refresh-token"))
                .andExpect(jsonPath("$.groups[4].modules[1].title").value("Refresh Token Rotasyonu"))
                .andExpect(jsonPath("$.groups[4].modules[1].phase").value(5))
                .andExpect(jsonPath("$.groups[4].modules[1].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[4].modules[1].laboratoryIds[0]").value("refresh-token"));
    }

    @Test
    void unknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "unknown")).andExpect(status().isNotFound());
    }

    private List<TraceEvent> assertExperiment(String slug, int tokenCount, List<Calculation> facts) throws Exception {
        var session = "refresh-token-" + UUID.randomUUID();
        var response = mvc.perform(get(BASE + slug)
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "refresh-token")
                        .header("X-Lab-Scenario", slug))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        String json = response.getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertThat(FULL_TOKEN.matcher(json).find()).isFalse();
        var result = MAPPER.readValue(json, RefreshTokenLabResult.class);
        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.tokens()).hasSize(tokenCount);
        assertThat(result.tokens().values())
                .allSatisfy(token -> assertThat(token).matches("[A-Za-z0-9_-]{6}…"));
        var expected = new ArrayList<>(facts);
        expected.add(fact("rows left by this request", 0));
        assertThat(result.calculations()).containsExactlyElementsOf(expected);

        var traceId = traceStore.summaries(session, 10).getFirst().traceId();
        var trace = traceStore.events(traceId).orElseThrow();
        assertThat(FULL_TOKEN.matcher(MAPPER.writeValueAsString(trace)).find()).isFalse();
        var checked = trace.stream()
                .filter(event -> event.data() != null && event.data().containsKey("calculations"))
                .toList();
        assertThat(checked).singleElement().satisfies(note -> {
            assertThat(note.className()).isEqualTo(RefreshTokenLabServiceImpl.class.getName());
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(note.status()).isEqualTo(TraceStatus.SUCCESS);
            JsonNode actual = MAPPER.valueToTree(note.data().get("calculations"));
            assertThat(actual).isEqualTo(MAPPER.valueToTree(expected));
        });
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM lab_sec_refresh_token", Long.class))
                .isZero();
        return trace;
    }

    private static Calculation fact(String expression, Object expected) {
        String value = expected.toString();
        return new Calculation(expression, expected.getClass().getSimpleName(), value, value, true);
    }
}
