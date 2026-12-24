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
import com.javadeeplab.springcore.validation.constraint.DateRangeValidator;
import com.javadeeplab.springcore.validation.constraint.SkuValidator;
import com.javadeeplab.springcore.validation.service.impl.CustomValidationLabServiceImpl;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceStore;

/** VAL-01 (#112): the custom validation lab runs without login and records OBSERVED violations and facts. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"education", "test"})
class CustomValidationLabIntegrationTest {

    private static final String BASE = "/api/v1/labs/spring-core/validation/";

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        IntegrationDatabase.register(registry);
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private TraceStore traceStore;

    @Test
    void customConstraintRejectsAbc1AndAcceptsAbc1234() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "custom-constraint")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "custom-validation")
                        .header("X-Lab-Scenario", "custom-constraint"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("custom-constraint"))
                .andExpect(jsonPath("$.calculations.length()").value(5))
                .andExpect(row(0, "violations for \"abc-1\"", "Integer", "1", "1"))
                .andExpect(row(1, "violation property path", "String", "sku", "sku"))
                .andExpect(row(2, "violation constraint", "String", "ValidSku", "ValidSku"))
                .andExpect(row(3, "violations for \"ABC-1234\"", "Integer", "0", "0"))
                .andExpect(row(4, "validator received the SkuRule bean", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent validation = validationEvent(events);
        assertThat(validation.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(validation.className()).isEqualTo(SkuValidator.class.getName());
        assertThat(validation.methodName()).isEqualTo("isValid");
        assertThat(validation.title()).isEqualTo("A custom @ValidSku constraint: 1 violation(s) for abc-1");
        assertThat(validation.data()).containsOnlyKeys("violations");
        assertThat(violationRows(validation)).hasSize(1).allSatisfy(violation -> {
            assertThat(violation).containsOnlyKeys("propertyPath", "constraint", "message", "invalidValue");
            assertThat(violation)
                    .containsEntry("propertyPath", "sku")
                    .containsEntry("constraint", "ValidSku")
                    .containsEntry("invalidValue", "abc-1");
        });
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(CustomValidationLabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("customConstraint");
        assertThat(checked.title()).isEqualTo("Checked 5 validation facts; 0 differ from the observed results");
        assertThat(calculationRows(checked)).hasSize(5).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void fieldOnlyDatesAcceptsAReversedRange() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "field-only-dates")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "custom-validation")
                        .header("X-Lab-Scenario", "field-only-dates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("field-only-dates"))
                .andExpect(jsonPath("$.calculations.length()").value(2))
                .andExpect(row(0, "violations", "Integer", "0", "0"))
                .andExpect(row(1, "check-out is before check-in", "Boolean", "true", "true"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent validation = validationEvent(events);
        assertThat(validation.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(validation.className()).isEqualTo(CustomValidationLabServiceImpl.NOT_NULL_VALIDATOR);
        assertThat(validation.methodName()).isEqualTo("isValid");
        assertThat(validation.title())
                .isEqualTo(
                        "Field constraints cannot compare two fields: 0 violation(s); check-out 2027-01-05 is before check-in 2027-01-10");
        assertThat(violationRows(validation)).isEmpty();
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.methodName()).isEqualTo("fieldOnlyDates");
        assertThat(checked.title()).isEqualTo("Checked 2 validation facts; 0 differ from the observed results");
        assertThat(calculationRows(checked)).hasSize(2).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void crossFieldDatesRejectsTheReversedRangeOnCheckOut() throws Exception {
        String session = "tab-" + UUID.randomUUID().toString().replace("-", "");
        mvc.perform(get(BASE + "cross-field-dates")
                        .header("X-Lab-Session", session)
                        .header("X-Lab-Id", "custom-validation")
                        .header("X-Lab-Scenario", "cross-field-dates"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.experiment").value("cross-field-dates"))
                .andExpect(jsonPath("$.calculations.length()").value(4))
                .andExpect(row(0, "violations", "Integer", "1", "1"))
                .andExpect(row(1, "violation property path", "String", "checkOut", "checkOut"))
                .andExpect(row(2, "violation constraint", "String", "ValidDateRange", "ValidDateRange"))
                .andExpect(row(3, "violations for a valid range", "Integer", "0", "0"));

        List<TraceEvent> events = labEvents(session);
        TraceEvent validation = validationEvent(events);
        assertThat(validation.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(validation.className()).isEqualTo(DateRangeValidator.class.getName());
        assertThat(validation.methodName()).isEqualTo("isValid");
        assertThat(validation.title())
                .isEqualTo("A class-level constraint catches the date range: 1 violation(s) on checkOut");
        assertThat(validation.data()).containsOnlyKeys("violations");
        assertThat(violationRows(validation)).hasSize(1).allSatisfy(violation -> {
            assertThat(violation).containsOnlyKeys("propertyPath", "constraint", "message", "invalidValue");
            assertThat(violation)
                    .containsEntry("propertyPath", "checkOut")
                    .containsEntry("constraint", "ValidDateRange")
                    .containsEntry("message", "check-out date must not be before check-in date");
        });
        TraceEvent checked = calculationsEvent(events);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.methodName()).isEqualTo("crossFieldDates");
        assertThat(checked.title()).isEqualTo("Checked 4 validation facts; 0 differ from the observed results");
        assertThat(calculationRows(checked)).hasSize(4).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    void anUnknownExperimentIsNotFound() throws Exception {
        mvc.perform(get(BASE + "pattern-regex")).andExpect(status().isNotFound());
    }

    @Test
    void theLabIsListedTranslatedAndRegisteredUnderSpringCore() throws Exception {
        mvc.perform(get("/api/v1/laboratories/custom-validation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("custom-validation"))
                .andExpect(jsonPath("$.title").value("Custom Validation Lab"))
                .andExpect(jsonPath("$.scenarios[0].title").value("A custom @ValidSku constraint"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Field constraints cannot compare two fields"))
                .andExpect(jsonPath("$.scenarios[2].title").value("A class-level constraint catches the date range"))
                .andExpect(jsonPath("$.visualizations.length()").value(4))
                .andExpect(jsonPath("$.visualizations[0]").value("calculation-view"))
                .andExpect(jsonPath("$.visualizations[1]").value("timeline"))
                .andExpect(jsonPath("$.visualizations[2]").value("source-panel"))
                .andExpect(jsonPath("$.visualizations[3]").value("mentor"));
        mvc.perform(get("/api/v1/laboratories/custom-validation").param("lang", "tr"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Özel Doğrulama Lab'ı"))
                .andExpect(jsonPath("$.scenarios[0].title").value("Özel @ValidSku kısıtı"))
                .andExpect(jsonPath("$.scenarios[1].title").value("Alan kısıtları iki alanı karşılaştıramaz"))
                .andExpect(jsonPath("$.scenarios[2].title").value("Sınıf düzeyindeki kısıt tarih aralığını yakalar"));
        mvc.perform(get("/api/v1/laboratories/catalog"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.groups[2].id").value("spring"))
                .andExpect(jsonPath("$.groups[2].modules[0].id").value("spring-core"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[0]").value("bean-graph"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[1]").value("self-invocation"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[2]").value("mapstruct-generated"))
                .andExpect(jsonPath("$.groups[2].modules[0].laboratoryIds[3]").value("custom-validation"));
    }

    private static org.springframework.test.web.servlet.ResultMatcher row(
            int index, String expression, String type, String value, String expected) {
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
                        && (e.data().containsKey("violations") || e.data().containsKey("calculations")))
                .toList();
    }

    private static TraceEvent validationEvent(List<TraceEvent> events) {
        return events.stream()
                .filter(e -> e.data().containsKey("violations"))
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
    private static List<Map<String, Object>> violationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("violations");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
