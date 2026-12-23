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

/** JC-02 (#84): the String pool and Integer cache lab runs without login and traces both objects of a comparison. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class IdentityLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/java-core/identity/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void newStringIsEqualButNotTheSameObject() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "new-string")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "string-pool-integer-cache")
                        .header("X-Lab-Scenario", "strings-compared-with-double-equals"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sameReference").value(false))
                .andExpect(jsonPath("$.equal").value(true))
                .andExpect(jsonPath("$.left.expression").value("String left = new String(\"java\")"));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("memory"))
                .extracting(TraceEvent::eventType)
                .containsExactly(EventType.NOTE, EventType.NOTE);
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("comparison"))
                .singleElement()
                .extracting(TraceEvent::title)
                .isEqualTo("left == right is false, left.equals(right) is true");
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "teleport")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/string-pool-integer-cache").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[3].title").value("Integer önbelleği: 127 ve 128"))
                .andExpect(jsonPath("$.visualizations[0]").value("memory-view"));
    }
}
