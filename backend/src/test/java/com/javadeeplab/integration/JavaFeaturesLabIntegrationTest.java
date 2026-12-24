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

/** MJ-02 (#97): the Java 21–25 features lab runs without login and adapts its facts to the running JVM. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class JavaFeaturesLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/modern-java/features/";
    private static final int FEATURE = Runtime.version().feature();

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void runtimeVersionReportsTheRunningJvmAndRecordsTheObservedNote() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        String vendor = System.getProperty("java.vendor", "unknown");
        var request = mvc.perform(get(BASE + "runtime-version")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "java-features")
                        .header("X-Lab-Scenario", "runtime-version"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("runtime-version"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(jsonPath("$.calculations[0].expression").value("Runtime.version().feature()"))
                .andExpect(jsonPath("$.calculations[0].value").value(String.valueOf(FEATURE)))
                .andExpect(jsonPath("$.calculations[0].type").value("Integer"))
                .andExpect(jsonPath("$.calculations[1].expression").value("System.getProperty(\"java.vendor\")"))
                .andExpect(jsonPath("$.calculations[1].value").value(vendor))
                .andExpect(jsonPath("$.calculations[2].value").value("present"))
                .andExpect(jsonPath("$.calculations[2].expected").value("present"))
                .andExpect(jsonPath("$.calculations[2].exact").value(true));
        if (FEATURE >= 24) {
            request.andExpect(jsonPath("$.calculations[3].value").value("present"))
                    .andExpect(jsonPath("$.calculations[3].expected").value("present"));
        } else {
            request.andExpect(jsonPath("$.calculations[3].value").value("unavailable on Java " + FEATURE))
                    .andExpect(jsonPath("$.calculations[3].expected").value("needs Java 24"));
        }
        if (FEATURE >= 25) {
            request.andExpect(jsonPath("$.calculations[4].value").value("present"))
                    .andExpect(jsonPath("$.calculations[4].expected").value("present"));
        } else {
            request.andExpect(jsonPath("$.calculations[4].value").value("unavailable on Java " + FEATURE))
                    .andExpect(jsonPath("$.calculations[4].expected").value("needs Java 25"));
        }
        request.andExpect(jsonPath("$.calculations[3].exact").value(true))
                .andExpect(jsonPath("$.calculations[4].exact").value(true));

        List<TraceEvent> events = traceStore
                .events(traceStore.summaries(session, 10).getFirst().traceId())
                .orElseThrow();
        List<TraceEvent> notes = events.stream()
                .filter(e -> e.data() != null && e.data().containsKey("calculations"))
                .toList();
        assertThat(notes).hasSize(1);
        TraceEvent observed = notes.getFirst();
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.title()).isEqualTo("Running on Java " + FEATURE + " (" + vendor + ")");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows =
                (List<Map<String, Object>>) observed.data().get("calculations");
        assertThat(rows).hasSize(5);
        assertThat(rows.getFirst())
                .containsOnlyKeys("expression", "type", "value", "expected", "exact")
                .containsEntry("type", "Integer")
                .containsEntry("value", String.valueOf(FEATURE));
        assertThat(rows.getFirst().get("expected")).isNull();
    }

    @Test
    void patternMatchingClassifiesSealedShapes() throws Exception {
        mvc.perform(get(BASE + "pattern-matching")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "java-features")
                        .header("X-Lab-Scenario", "pattern-matching"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("pattern-matching"))
                .andExpect(jsonPath("$.calculations[0].expression").value("classify(new Circle(5))"))
                .andExpect(jsonPath("$.calculations[0].value").value("circle 5"))
                .andExpect(jsonPath("$.calculations[1].value").value("large circle"))
                .andExpect(jsonPath("$.calculations[2].value").value("rectangle 3x4"))
                .andExpect(jsonPath("$.calculations[3].value").value("square rectangle 4"))
                .andExpect(jsonPath("$.calculations[4].value").value("square 6"))
                .andExpect(jsonPath("$.calculations[5].value").value("3"))
                .andExpect(jsonPath("$.calculations[5].type").value("Integer"))
                .andExpect(jsonPath("$.calculations[5].exact").value(true));
    }

    @Test
    void sequencedCollectionsShowsTheNewApiAndThePre21Ways() throws Exception {
        mvc.perform(get(BASE + "sequenced-collections")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "java-features")
                        .header("X-Lab-Scenario", "sequenced-collections"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("sequenced-collections"))
                .andExpect(jsonPath("$.calculations.length()").value(20))
                .andExpect(jsonPath("$.calculations[1].expression").value("list.getFirst()"))
                .andExpect(jsonPath("$.calculations[1].value").value("10"))
                .andExpect(jsonPath("$.calculations[2].expression").value("list.getLast()"))
                .andExpect(jsonPath("$.calculations[2].value").value("30"))
                .andExpect(jsonPath("$.calculations[3].expression").value("list.get(0) // before Java 21"))
                .andExpect(jsonPath("$.calculations[3].value").value("10"))
                .andExpect(jsonPath("$.calculations[5].value").value("[30, 20, 10]"))
                .andExpect(jsonPath("$.calculations[6].value").value("[0, 10, 20, 30]"))
                .andExpect(jsonPath("$.calculations[8].value").value("b"))
                .andExpect(jsonPath("$.calculations[11].value").value("[c, a, b]"))
                .andExpect(jsonPath("$.calculations[14].value").value("one=1"))
                .andExpect(jsonPath("$.calculations[18].value").value("three=3"))
                .andExpect(jsonPath("$.calculations[19].value").value("{one=1, two=2}"))
                .andExpect(jsonPath("$.calculations[19].exact").value(true));
    }

    @Test
    void streamGatherersRunsForRealOnJava24AndNewerAndReportsUnavailableBefore() throws Exception {
        var request = mvc.perform(get(BASE + "stream-gatherers")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "java-features")
                        .header("X-Lab-Scenario", "stream-gatherers"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("stream-gatherers"))
                .andExpect(jsonPath("$.calculations.length()").value(1))
                .andExpect(jsonPath("$.calculations[0].expression")
                        .value("Stream.of(1, 2, 3, 4, 5, 6, 7).gather(Gatherers.windowFixed(3)).toList()"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true));
        if (FEATURE >= 24) {
            request.andExpect(jsonPath("$.calculations[0].type").value("List"))
                    .andExpect(jsonPath("$.calculations[0].value").value("[[1, 2, 3], [4, 5, 6], [7]]"))
                    .andExpect(jsonPath("$.calculations[0].expected").value("[[1, 2, 3], [4, 5, 6], [7]]"));
        } else {
            request.andExpect(jsonPath("$.calculations[0].type").value("String"))
                    .andExpect(jsonPath("$.calculations[0].value").value("unavailable on Java " + FEATURE))
                    .andExpect(jsonPath("$.calculations[0].expected").value("needs Java 24"));
        }
    }

    @Test
    void scopedValuesRunsForRealOnJava25AndNewerAndReportsUnavailableBefore() throws Exception {
        var request = mvc.perform(get(BASE + "scoped-values")
                        .header(
                                "X-Lab-Session",
                                "tab-" + UUID.randomUUID().toString().replace("-", ""))
                        .header("X-Lab-Id", "java-features")
                        .header("X-Lab-Scenario", "scoped-values"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("scoped-values"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(jsonPath("$.calculations[0].expression")
                        .value("ScopedValue.where(key, \"alice\").run(() -> key.get())"))
                .andExpect(jsonPath("$.calculations[0].exact").value(true))
                .andExpect(jsonPath("$.calculations[1].exact").value(true));
        if (FEATURE >= 25) {
            request.andExpect(jsonPath("$.calculations[0].value").value("alice"))
                    .andExpect(jsonPath("$.calculations[0].expected").value("alice"))
                    .andExpect(jsonPath("$.calculations[1].value").value("false"))
                    .andExpect(jsonPath("$.calculations[1].expected").value("false"))
                    .andExpect(jsonPath("$.calculations[1].type").value("Boolean"));
        } else {
            request.andExpect(jsonPath("$.calculations[0].value").value("unavailable on Java " + FEATURE))
                    .andExpect(jsonPath("$.calculations[0].expected").value("needs Java 25"))
                    .andExpect(jsonPath("$.calculations[1].value").value("unavailable on Java " + FEATURE))
                    .andExpect(jsonPath("$.calculations[1].expected").value("needs Java 25"));
        }
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "virtual-threads")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedAndTranslated() throws Exception {
        mvc.perform(get("/api/v1/laboratories/java-features").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenarios[0].title").value("Hangi Java çalışıyor?"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Sequenced koleksiyonlar ve eski yol"))
                .andExpect(jsonPath("$.scenarios[4].title").value("Java 25+ üzerinde ScopedValue"))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[1].modules[2].id").value("modern-java"))
                .andExpect(jsonPath("$.groups[1].modules[2].status").value("PARTIAL"))
                .andExpect(jsonPath("$.groups[1].modules[2].laboratoryIds[0]").value("stream-pipeline"))
                .andExpect(jsonPath("$.groups[1].modules[2].laboratoryIds[1]").value("java-features"));
    }
}
