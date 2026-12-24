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

/** JC-03 (#86): the BigDecimal money lab runs without login and traces every calculation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class MoneyLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/java-core/money/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void doubleSumIsNotPointThree() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(post(BASE + "double-sum")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "bigdecimal-money")
                        .header("X-Lab-Scenario", "double-loses-cents"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculations[0].value").value("0.30000000000000004"))
                .andExpect(jsonPath("$.calculations[0].expected").value("0.3"))
                .andExpect(jsonPath("$.calculations[0].exact").value(false))
                .andExpect(jsonPath("$.mismatches").value(2));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        assertThat(events)
                .filteredOn(e -> e.data() != null && e.data().containsKey("calculations"))
                .singleElement()
                .extracting(TraceEvent::title)
                .isEqualTo("The JVM computed 2 values; 2 differ from the expected amount");
    }

    @Test
    void aNonTerminatingDivisionIsAnAnswerNotAnError() throws Exception {
        mvc.perform(post(BASE + "divide-non-terminating"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.calculations[0].type").value("ArithmeticException"));
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(post(BASE + "print-money")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/bigdecimal-money").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[4].title").value("HALF_UP ve HALF_EVEN"))
                .andExpect(jsonPath("$.scenarios[0].title").value("double kuruşları kaybeder"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"));
    }
}
