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
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** JC-01 (#79): the pass-by-value lab runs without login and records the memory of both frames in the trace. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class PassByValueLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/java-core/pass-by-value/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void swapRunsAnonymouslyAndTheCallerKeepsItsReferences() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "swap")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "pass-by-value")
                        .header("X-Lab-Scenario", "swap-does-not-swap"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.callerChanged").value(false))
                .andExpect(jsonPath("$.after[0].value").value("Ada"));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("memory"))
                .extracting(TraceEvent::eventType)
                .containsExactly(EventType.NOTE, EventType.METHOD_ENTER, EventType.METHOD_EXIT, EventType.NOTE);
        assertThat(events).extracting(TraceEvent::laboratoryId).contains("pass-by-value");
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "teleport")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/pass-by-value").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("swap() yer değiştirmez"))
                .andExpect(jsonPath("$.visualizations[0]").value("memory-view"));
    }
}
