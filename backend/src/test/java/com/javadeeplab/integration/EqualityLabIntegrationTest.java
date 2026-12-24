package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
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
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** JC-04 (#88): the equals & hashCode lab runs without login and traces every calculation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class EqualityLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/java-core/equality/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void equalsWithoutHashCodeKeepsBothPointsInTheSet() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "equals-only")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "equals-hashcode")
                        .header("X-Lab-Scenario", "equals-without-hash-code"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculations[0].value").value("true"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].value").value("false"))
                .andExpect(jsonPath("$.calculations[1].expected").value("true"))
                .andExpect(jsonPath("$.calculations[1].exact").value(false))
                .andExpect(jsonPath("$.calculations[2].value").value("2"))
                .andExpect(jsonPath("$.mismatches").value(3));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("calculations"))
                .singleElement()
                .extracting(TraceEvent::title)
                .isEqualTo("The JVM computed 4 values; 3 differ from the expected answer");
    }

    @Test
    void overridingEqualsAndHashCodeKeepsOneCopy() throws Exception {
        mvc.perform(post(BASE + "equals-and-hash-code"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculations[1].value").value("true"))
                .andExpect(jsonPath("$.calculations[2].value").value("1"))
                .andExpect(jsonPath("$.calculations[3].value").value("true"))
                .andExpect(jsonPath("$.calculations[3].exact").value(true))
                .andExpect(jsonPath("$.mismatches").value(0));
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "print-point")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/equals-hashcode").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Ezme yok: iki kopya"))
                .andExpect(jsonPath("$.scenarios[1].title").value("hashCode olmadan equals"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"));
    }
}
