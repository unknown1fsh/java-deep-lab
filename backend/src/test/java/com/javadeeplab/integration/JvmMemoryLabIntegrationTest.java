package com.javadeeplab.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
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
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** JVM-01 (#99): the isolated JVM OOM & GC lab runs child processes without login and records OBSERVED notes. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class JvmMemoryLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/jvm/memory/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void heapOomRunsInAChildJvmAndRecordsLaunchAndResultNotes() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "heap-oom")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jvm-memory")
                        .header("X-Lab-Scenario", "heap-oom"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("heap-oom"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(jsonPath("$.calculations[0].expression").value("child process exit code"))
                .andExpect(jsonPath("$.calculations[0].type").value("Integer"))
                .andExpect(jsonPath("$.calculations[0].value").value("3"))
                .andExpect(jsonPath("$.calculations[0].expected").value("3"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].expression").value("OutOfMemoryError message"))
                .andExpect(jsonPath("$.calculations[1].type").value("String"))
                .andExpect(jsonPath("$.calculations[1].value").value("Java heap space"))
                .andExpect(jsonPath("$.calculations[1].expected").value("Java heap space"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true))
                .andExpect(jsonPath("$.calculations[3].expression").value("allocated MB < 64 (-Xmx64m)"))
                .andExpect(jsonPath("$.calculations[3].value").value("true"))
                .andExpect(jsonPath("$.calculations[3].exact").value(true));

        TraceEvent launch = notes(session).stream()
                .filter(e -> e.data() != null && e.data().containsKey("command"))
                .findFirst()
                .orElseThrow();
        assertThat(launch.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(launch.title())
                .contains("Launched isolated child JVM")
                .contains("-Xmx64m")
                .contains("MemoryWorker leak");
        assertThat((Integer) launch.data().get("exitCode")).isEqualTo(3);

        TraceEvent observed = notes(session).stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.title()).contains("ran out of memory").contains("exit code 3");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows =
                (List<Map<String, Object>>) observed.data().get("calculations");
        assertThat(rows).hasSize(4);
        assertThat(rows.getFirst())
                .containsOnlyKeys("expression", "type", "value", "expected", "exact")
                .containsEntry("type", "Integer")
                .containsEntry("value", "3");
    }

    @Test
    void noLeakSurvives256MbWithExitCode0() throws Exception {
        mvc.perform(get(BASE + "no-leak")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "jvm-memory")
                        .header("X-Lab-Scenario", "no-leak"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("no-leak"))
                .andExpect(jsonPath("$.calculations[0].value").value("0"))
                .andExpect(jsonPath("$.calculations[0].expected").value("0"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].value").value("256"))
                .andExpect(jsonPath("$.calculations[1].expected").value("256"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true))
                .andExpect(jsonPath("$.calculations[3].value").value("true"))
                .andExpect(jsonPath("$.calculations[3].expected").value("true"))
                .andExpect(jsonPath("$.calculations[3].exact").value(true));
    }

    @Test
    void gcLogReportsRealGcPauseCountAndTotalPauseTime() throws Exception {
        mvc.perform(get(BASE + "gc-log")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "jvm-memory")
                        .header("X-Lab-Scenario", "gc-log"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("gc-log"))
                .andExpect(jsonPath("$.calculations[0].value").value("0"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].value").value("true"))
                .andExpect(jsonPath("$.calculations[1].expected").value("true"))
                .andExpect(jsonPath("$.calculations[1].exact").value(true))
                .andExpect(jsonPath("$.calculations[5].type").value("Double"))
                .andExpect(jsonPath("$.calculations[6].value").value("true"))
                .andExpect(jsonPath("$.calculations[6].exact").value(true));
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "stack-overflow")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/jvm-memory").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Tutulan diziler bellekten taşar"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Referansı bırakmak 256 MB'ı atlatır"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Gerçek bir GC günlüğünü okumak"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[3].id").value("jvm-memory"))
                .andExpect(jsonPath("$.groups[1].modules[3].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[3].laboratoryIds[0]").value("jvm-memory"));
    }

    private List<TraceEvent> notes(String session) {
        return traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
    }
}
