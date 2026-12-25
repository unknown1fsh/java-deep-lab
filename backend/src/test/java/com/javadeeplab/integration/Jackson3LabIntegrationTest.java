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
import org.springframework.test.web.servlet.ResultMatcher;

import com.javadeeplab.integration.support.IntegrationDatabase;
import com.javadeeplab.springcore.jackson.model.Jackson3LabExperiment;
import com.javadeeplab.springcore.jackson.service.impl.Jackson3LabServiceImpl;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

import tools.jackson.databind.json.JsonMapper;

/** JKS-01 (#144): the Jackson 3 defaults lab runs without login and records the measured side-by-side facts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class Jackson3LabIntegrationTest {

    private static final String BASE = "/api/v1/labs/spring-core/jackson/";
    private static final String ISO_JSON = "{\"date\":\"2026-03-15\",\"instant\":\"2026-03-15T10:30:00Z\"}";
    private static final String TIMESTAMP_JSON = "{\"date\":[2026,3,15],\"instant\":1773570600.000000000}";
    private static final String MISMATCHED = "tools.jackson.databind.exc.MismatchedInputException";
    private static final String STREAM_READ = "tools.jackson.core.exc.StreamReadException";
    private static final String UNRECOGNIZED = "tools.jackson.databind.exc.UnrecognizedPropertyException";
    private static final String UNEXPECTED_END = "tools.jackson.core.exc.UnexpectedEndOfInputException";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void datesShowsJackson3IsoStringsAndJackson2Timestamps() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "dates")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "dates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("dates"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "WRITE_DATES_AS_TIMESTAMPS plain", "Boolean", "false", "false"))
                .andExpect(row(1, "WRITE_DATES_AS_TIMESTAMPS boot", "Boolean", "false", "false"))
                .andExpect(row(2, "WRITE_DATES_AS_TIMESTAMPS jackson2", "Boolean", "true", "true"))
                .andExpect(row(3, "plain JSON", "String", ISO_JSON, ISO_JSON))
                .andExpect(row(4, "boot JSON", "String", ISO_JSON, ISO_JSON))
                .andExpect(row(5, "jackson2 JSON", "String", TIMESTAMP_JSON, TIMESTAMP_JSON));

        List<TraceEvent> events = labEvents(session);
        TraceEvent observed = resultsEvent(events);
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.className()).isEqualTo(JsonMapper.class.getName());
        assertThat(observed.methodName()).isEqualTo("writeValueAsString");
        assertThat(observed.title())
                .isEqualTo(
                        "dates: Jackson 3 writes java.time values as ISO-8601 strings, Jackson 2 wrote numeric timestamps");
        assertThat(observed.data()).containsOnlyKeys("results");
        assertThat(resultRows(observed))
                .extracting(row -> row.get("mapper"))
                .containsExactly("plain", "boot", "jackson2");
        assertThat(resultRows(observed))
                .extracting(row -> row.get("outcome"))
                .containsExactly(ISO_JSON, ISO_JSON, TIMESTAMP_JSON);
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(Jackson3LabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("dates");
        assertThat(checked.title()).isEqualTo("Checked 6 Jackson 3 default facts; 0 differ from the observed results");
        assertThat(calculationRows(checked)).hasSize(6).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void propertyOrderSortsKeysOnTheBootBeanToo() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "property-order")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "property-order"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("property-order"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "SORT_PROPERTIES_ALPHABETICALLY plain", "Boolean", "true", "true"))
                .andExpect(row(1, "SORT_PROPERTIES_ALPHABETICALLY boot", "Boolean", "true", "true"))
                .andExpect(row(2, "SORT_PROPERTIES_ALPHABETICALLY jackson2", "Boolean", "false", "false"))
                .andExpect(row(3, "plain JSON key order", "String", "apple,mango,zebra", "apple,mango,zebra"))
                .andExpect(row(4, "boot JSON key order", "String", "apple,mango,zebra", "apple,mango,zebra"))
                .andExpect(row(5, "jackson2 JSON key order", "String", "zebra,apple,mango", "zebra,apple,mango"));

        List<TraceEvent> events = labEvents(session);
        assertThat(resultsEvent(events).title())
                .isEqualTo("property order: plain writes apple,mango,zebra, Jackson 2 writes zebra,apple,mango");
        assertThat(calculationsEvent(events).methodName()).isEqualTo("propertyOrder");
        assertThat(calculationRows(calculationsEvent(events))).hasSize(6);
    }

    @Test
    void nullPrimitiveThrowsOnPlainAndBootAndGivesZeroForJackson2() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "null-primitive")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "null-primitive"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("null-primitive"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "FAIL_ON_NULL_FOR_PRIMITIVES plain", "Boolean", "true", "true"))
                .andExpect(row(1, "FAIL_ON_NULL_FOR_PRIMITIVES boot", "Boolean", "true", "true"))
                .andExpect(row(2, "FAIL_ON_NULL_FOR_PRIMITIVES jackson2", "Boolean", "false", "false"))
                .andExpect(row(3, "plain {\"count\":null}", "String", MISMATCHED, MISMATCHED))
                .andExpect(row(4, "boot {\"count\":null}", "String", MISMATCHED, MISMATCHED))
                .andExpect(
                        row(5, "jackson2 {\"count\":null}", "String", "CountHolder[count=0]", "CountHolder[count=0]"));

        List<TraceEvent> events = labEvents(session);
        assertThat(resultsEvent(events).methodName()).isEqualTo("readValue");
        assertThat(resultsEvent(events).title())
                .isEqualTo(
                        "null into an int: Jackson 3 throws " + MISMATCHED + ", Jackson 2 gives CountHolder[count=0]");
        assertThat(calculationsEvent(events).methodName()).isEqualTo("nullPrimitive");
        assertThat(calculationRows(calculationsEvent(events))).hasSize(6);
    }

    @Test
    void trailingTokensThrowOnPlainAndBootAndAreIgnoredForJackson2() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "trailing-tokens")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "trailing-tokens"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("trailing-tokens"))
                .andExpect(jsonPath("$.calculations.length()").value(8))
                .andExpect(row(0, "FAIL_ON_TRAILING_TOKENS plain", "Boolean", "true", "true"))
                .andExpect(row(1, "FAIL_ON_TRAILING_TOKENS boot", "Boolean", "true", "true"))
                .andExpect(row(2, "FAIL_ON_TRAILING_TOKENS jackson2", "Boolean", "false", "false"))
                .andExpect(row(3, "plain {\"a\":1} {\"a\":2}", "String", MISMATCHED, MISMATCHED))
                .andExpect(row(4, "boot {\"a\":1} {\"a\":2}", "String", MISMATCHED, MISMATCHED))
                .andExpect(row(5, "jackson2 {\"a\":1} {\"a\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]"))
                .andExpect(row(6, "plain {\"a\":1}x", "String", STREAM_READ, STREAM_READ))
                .andExpect(row(7, "jackson2 {\"a\":1}x", "String", "SingleValue[a=1]", "SingleValue[a=1]"));

        List<TraceEvent> events = labEvents(session);
        assertThat(resultsEvent(events).title())
                .isEqualTo("trailing tokens: Jackson 3 throws " + MISMATCHED + ", Jackson 2 reads SingleValue[a=1]");
        assertThat(calculationsEvent(events).methodName()).isEqualTo("trailingTokens");
        assertThat(calculationRows(calculationsEvent(events))).hasSize(8);
    }

    @Test
    void unknownPropertiesAreIgnoredOnPlainAndBootAndRejectedForJackson2() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "unknown-properties")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "unknown-properties"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("unknown-properties"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "FAIL_ON_UNKNOWN_PROPERTIES plain", "Boolean", "false", "false"))
                .andExpect(row(1, "FAIL_ON_UNKNOWN_PROPERTIES boot", "Boolean", "false", "false"))
                .andExpect(row(2, "FAIL_ON_UNKNOWN_PROPERTIES jackson2", "Boolean", "true", "true"))
                .andExpect(row(3, "plain {\"a\":1,\"extra\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]"))
                .andExpect(row(4, "boot {\"a\":1,\"extra\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]"))
                .andExpect(row(5, "jackson2 {\"a\":1,\"extra\":2}", "String", UNRECOGNIZED, UNRECOGNIZED));

        List<TraceEvent> events = labEvents(session);
        assertThat(resultsEvent(events).title())
                .isEqualTo("unknown properties: plain FAIL_ON_UNKNOWN_PROPERTIES is false, Jackson 2 is true");
        assertThat(calculationsEvent(events).methodName()).isEqualTo("unknownProperties");
        assertThat(calculationRows(calculationsEvent(events))).hasSize(6);
    }

    @Test
    void exceptionsShowsUncheckedJacksonExceptionAndTheMalformedReadType() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "exceptions")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "jackson3")
                        .header("X-Lab-Scenario", "exceptions"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("exceptions"))
                .andExpect(jsonPath("$.calculations.length()").value(6))
                .andExpect(row(0, "JacksonException extends RuntimeException", "Boolean", "true", "true"))
                .andExpect(row(1, "JacksonException extends IOException", "Boolean", "false", "false"))
                .andExpect(row(
                        2,
                        "JacksonException superclass",
                        "String",
                        "java.lang.RuntimeException",
                        "java.lang.RuntimeException"))
                .andExpect(row(3, "plain malformed JSON exception", "String", UNEXPECTED_END, UNEXPECTED_END))
                .andExpect(row(4, "boot malformed JSON exception", "String", UNEXPECTED_END, UNEXPECTED_END))
                .andExpect(row(5, "plain thrown type is a JacksonException", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent observed = resultsEvent(events);
        assertThat(observed.className()).isEqualTo(UNEXPECTED_END);
        assertThat(observed.methodName()).isEqualTo("readValue");
        assertThat(observed.title())
                .isEqualTo("malformed JSON throws " + UNEXPECTED_END + ", a subclass of java.lang.RuntimeException");
        assertThat(resultRows(observed)).hasSize(3);
        assertThat(calculationsEvent(events).methodName()).isEqualTo("exceptions");
        assertThat(calculationRows(calculationsEvent(events))).hasSize(6);
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "dates-as-timestamps")).andExpect(status().isNotFound());
    }

    @Test
    void everyExperimentHasOnlyExactCalculations() throws Exception {
        for (Jackson3LabExperiment experiment : Jackson3LabExperiment.values()) {
            String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
            mvc.perform(get(BASE + experiment.slug())
                            .header("X-Lab-Session", session)
                            .header("X-Lab-Id", "jackson3")
                            .header("X-Lab-Scenario", experiment.slug()))
                    .andExpect(status().isOk());
            TraceEvent checked = calculationsEvent(labEvents(session));
            assertThat(calculationRows(checked))
                    .as(experiment.slug())
                    .isNotEmpty()
                    .allSatisfy(row -> assertThat(row).containsEntry("exact", true));
        }
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderSpringCore() throws Exception {
        mvc.perform(get("/api/v1/laboratories/jackson3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("jackson3"))
                .andExpect(jsonPath("$.title").value("Jackson 3 Defaults Lab"))
                .andExpect(jsonPath("$.scenarios.length()").value(6))
                .andExpect(jsonPath("$.scenarios[0].id").value("dates"))
                .andExpect(
                        jsonPath("$.scenarios[0].title")
                                .value(
                                        "dates: Jackson 3 writes java.time values as ISO-8601 strings, Jackson 2 wrote numeric timestamps"))
                .andExpect(jsonPath("$.visualizations.length()").value(4))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[2]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[3]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/jackson3").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Jackson 3 Varsayılanları Lab'ı"))
                .andExpect(
                        jsonPath("$.scenarios[0].title")
                                .value(
                                        "dates: Jackson 3 java.time değerlerini ISO-8601 metni olarak yazar, Jackson 2 sayısal timestamp yazıyordu"))
                .andExpect(jsonPath("$.scenarios[5].title")
                        .value("exceptions: Jackson 3 unchecked JacksonException alt sınıfları fırlatır"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[2].id").value("spring"))
                .andExpect(jsonPath("$.groups[2].modules[0].id").value("spring-core"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[0]").value("bean-graph"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[1]").value("self-invocation"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[2]").value("mapstruct-generated"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[3]").value("custom-validation"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[4]").value("jackson3"));
    }

    private static ResultMatcher row(int index, String expression, String type, String value, String expected) {
        return result -> {
            jsonPath("$.calculations[" + index + "].expression")
                    .value(expression)
                    .match(result);
            jsonPath("$.calculations[" + index + "].type").value(type).match(result);
            jsonPath("$.calculations[" + index + "].value").value(value).match(result);
            jsonPath("$.calculations[" + index + "].expected").value(expected).match(result);
            jsonPath("$.calculations[" + index + "].exact").value(true).match(result);
        };
    }

    private List<TraceEvent> labEvents(String session) {
        return traceStore.events(traceStore.summaries(session, 10).getFirst().traceId()).orElseThrow().stream()
                .filter(e -> e.data() != null
                        && (e.data().containsKey("results") || e.data().containsKey("calculations")))
                .toList();
    }

    private static TraceEvent resultsEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("results"))
                .findFirst()
                .orElseThrow();
    }

    private static TraceEvent calculationsEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("calculations"))
                .findFirst()
                .orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> resultRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("results");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
