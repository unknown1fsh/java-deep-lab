package com.javadeeplab.springcore.jackson.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult;
import com.javadeeplab.springcore.jackson.dto.Jackson3LabResult.Calculation;
import com.javadeeplab.springcore.jackson.model.Jackson3LabExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import tools.jackson.databind.json.JsonMapper;

/** Runs each Jackson 3 defaults experiment on a plain builder plus a Boot-like mapper and checks the facts. */
class Jackson3LabServiceImplTest {

    private static final String ISO_JSON = "{\"date\":\"2026-03-15\",\"instant\":\"2026-03-15T10:30:00Z\"}";
    private static final String TIMESTAMP_JSON = "{\"date\":[2026,3,15],\"instant\":1773570600.000000000}";
    private static final String MISMATCHED = "tools.jackson.databind.exc.MismatchedInputException";
    private static final String STREAM_READ = "tools.jackson.core.exc.StreamReadException";
    private static final String UNRECOGNIZED = "tools.jackson.databind.exc.UnrecognizedPropertyException";
    private static final String UNEXPECTED_END = "tools.jackson.core.exc.UnexpectedEndOfInputException";

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final Jackson3LabServiceImpl service =
            new Jackson3LabServiceImpl(JsonMapper.builder().build(), recorder);

    @Test
    @Timeout(20)
    void datesComparesIsoStringsWithNumericTimestamps() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.DATES);

        assertThat(result.experiment()).isEqualTo("dates");
        assertThat(calculation(result, "WRITE_DATES_AS_TIMESTAMPS plain"))
                .isEqualTo(new Calculation("WRITE_DATES_AS_TIMESTAMPS plain", "Boolean", "false", "false", true));
        assertThat(calculation(result, "WRITE_DATES_AS_TIMESTAMPS boot"))
                .isEqualTo(new Calculation("WRITE_DATES_AS_TIMESTAMPS boot", "Boolean", "false", "false", true));
        assertThat(calculation(result, "WRITE_DATES_AS_TIMESTAMPS jackson2"))
                .isEqualTo(new Calculation("WRITE_DATES_AS_TIMESTAMPS jackson2", "Boolean", "true", "true", true));
        assertThat(calculation(result, "plain JSON"))
                .isEqualTo(new Calculation("plain JSON", "String", ISO_JSON, ISO_JSON, true));
        assertThat(calculation(result, "boot JSON"))
                .isEqualTo(new Calculation("boot JSON", "String", ISO_JSON, ISO_JSON, true));
        assertThat(calculation(result, "jackson2 JSON"))
                .isEqualTo(new Calculation("jackson2 JSON", "String", TIMESTAMP_JSON, TIMESTAMP_JSON, true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(6);
    }

    @Test
    @Timeout(20)
    void propertyOrderComparesAlphabeticalAndDeclaredKeyOrder() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.PROPERTY_ORDER);

        assertThat(result.experiment()).isEqualTo("property-order");
        assertThat(calculation(result, "SORT_PROPERTIES_ALPHABETICALLY plain"))
                .isEqualTo(new Calculation("SORT_PROPERTIES_ALPHABETICALLY plain", "Boolean", "true", "true", true));
        assertThat(calculation(result, "SORT_PROPERTIES_ALPHABETICALLY boot"))
                .isEqualTo(new Calculation("SORT_PROPERTIES_ALPHABETICALLY boot", "Boolean", "true", "true", true));
        assertThat(calculation(result, "SORT_PROPERTIES_ALPHABETICALLY jackson2"))
                .isEqualTo(
                        new Calculation("SORT_PROPERTIES_ALPHABETICALLY jackson2", "Boolean", "false", "false", true));
        assertThat(calculation(result, "plain JSON key order"))
                .isEqualTo(new Calculation(
                        "plain JSON key order", "String", "apple,mango,zebra", "apple,mango,zebra", true));
        assertThat(calculation(result, "boot JSON key order"))
                .isEqualTo(new Calculation(
                        "boot JSON key order", "String", "apple,mango,zebra", "apple,mango,zebra", true));
        assertThat(calculation(result, "jackson2 JSON key order"))
                .isEqualTo(new Calculation(
                        "jackson2 JSON key order", "String", "zebra,apple,mango", "zebra,apple,mango", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(6);
    }

    @Test
    @Timeout(20)
    void nullPrimitiveThrowsInJackson3AndGivesZeroInJackson2() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.NULL_PRIMITIVE);

        assertThat(result.experiment()).isEqualTo("null-primitive");
        assertThat(calculation(result, "FAIL_ON_NULL_FOR_PRIMITIVES plain"))
                .isEqualTo(new Calculation("FAIL_ON_NULL_FOR_PRIMITIVES plain", "Boolean", "true", "true", true));
        assertThat(calculation(result, "FAIL_ON_NULL_FOR_PRIMITIVES boot"))
                .isEqualTo(new Calculation("FAIL_ON_NULL_FOR_PRIMITIVES boot", "Boolean", "true", "true", true));
        assertThat(calculation(result, "FAIL_ON_NULL_FOR_PRIMITIVES jackson2"))
                .isEqualTo(new Calculation("FAIL_ON_NULL_FOR_PRIMITIVES jackson2", "Boolean", "false", "false", true));
        assertThat(calculation(result, "plain {\"count\":null}"))
                .isEqualTo(new Calculation("plain {\"count\":null}", "String", MISMATCHED, MISMATCHED, true));
        assertThat(calculation(result, "boot {\"count\":null}"))
                .isEqualTo(new Calculation("boot {\"count\":null}", "String", MISMATCHED, MISMATCHED, true));
        assertThat(calculation(result, "jackson2 {\"count\":null}"))
                .isEqualTo(new Calculation(
                        "jackson2 {\"count\":null}", "String", "CountHolder[count=0]", "CountHolder[count=0]", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(6);
    }

    @Test
    @Timeout(20)
    void trailingTokensAreRejectedInJackson3AndIgnoredInJackson2() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.TRAILING_TOKENS);

        assertThat(result.experiment()).isEqualTo("trailing-tokens");
        assertThat(calculation(result, "FAIL_ON_TRAILING_TOKENS plain"))
                .isEqualTo(new Calculation("FAIL_ON_TRAILING_TOKENS plain", "Boolean", "true", "true", true));
        assertThat(calculation(result, "FAIL_ON_TRAILING_TOKENS boot"))
                .isEqualTo(new Calculation("FAIL_ON_TRAILING_TOKENS boot", "Boolean", "true", "true", true));
        assertThat(calculation(result, "FAIL_ON_TRAILING_TOKENS jackson2"))
                .isEqualTo(new Calculation("FAIL_ON_TRAILING_TOKENS jackson2", "Boolean", "false", "false", true));
        assertThat(calculation(result, "plain {\"a\":1} {\"a\":2}"))
                .isEqualTo(new Calculation("plain {\"a\":1} {\"a\":2}", "String", MISMATCHED, MISMATCHED, true));
        assertThat(calculation(result, "boot {\"a\":1} {\"a\":2}"))
                .isEqualTo(new Calculation("boot {\"a\":1} {\"a\":2}", "String", MISMATCHED, MISMATCHED, true));
        assertThat(calculation(result, "jackson2 {\"a\":1} {\"a\":2}"))
                .isEqualTo(new Calculation(
                        "jackson2 {\"a\":1} {\"a\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]", true));
        assertThat(calculation(result, "plain {\"a\":1}x"))
                .isEqualTo(new Calculation("plain {\"a\":1}x", "String", STREAM_READ, STREAM_READ, true));
        assertThat(calculation(result, "jackson2 {\"a\":1}x"))
                .isEqualTo(
                        new Calculation("jackson2 {\"a\":1}x", "String", "SingleValue[a=1]", "SingleValue[a=1]", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(8);
    }

    @Test
    @Timeout(20)
    void unknownPropertiesAreIgnoredInJackson3AndRejectedInJackson2() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.UNKNOWN_PROPERTIES);

        assertThat(result.experiment()).isEqualTo("unknown-properties");
        assertThat(calculation(result, "FAIL_ON_UNKNOWN_PROPERTIES plain"))
                .isEqualTo(new Calculation("FAIL_ON_UNKNOWN_PROPERTIES plain", "Boolean", "false", "false", true));
        assertThat(calculation(result, "FAIL_ON_UNKNOWN_PROPERTIES boot"))
                .isEqualTo(new Calculation("FAIL_ON_UNKNOWN_PROPERTIES boot", "Boolean", "false", "false", true));
        assertThat(calculation(result, "FAIL_ON_UNKNOWN_PROPERTIES jackson2"))
                .isEqualTo(new Calculation("FAIL_ON_UNKNOWN_PROPERTIES jackson2", "Boolean", "true", "true", true));
        assertThat(calculation(result, "plain {\"a\":1,\"extra\":2}"))
                .isEqualTo(new Calculation(
                        "plain {\"a\":1,\"extra\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]", true));
        assertThat(calculation(result, "boot {\"a\":1,\"extra\":2}"))
                .isEqualTo(new Calculation(
                        "boot {\"a\":1,\"extra\":2}", "String", "SingleValue[a=1]", "SingleValue[a=1]", true));
        assertThat(calculation(result, "jackson2 {\"a\":1,\"extra\":2}"))
                .isEqualTo(
                        new Calculation("jackson2 {\"a\":1,\"extra\":2}", "String", UNRECOGNIZED, UNRECOGNIZED, true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(6);
    }

    @Test
    @Timeout(20)
    void exceptionsShowsJacksonExceptionIsAnUncheckedRuntimeException() {
        Jackson3LabResult result = service.run(Jackson3LabExperiment.EXCEPTIONS);

        assertThat(result.experiment()).isEqualTo("exceptions");
        assertThat(calculation(result, "JacksonException extends RuntimeException"))
                .isEqualTo(
                        new Calculation("JacksonException extends RuntimeException", "Boolean", "true", "true", true));
        assertThat(calculation(result, "JacksonException extends IOException"))
                .isEqualTo(new Calculation("JacksonException extends IOException", "Boolean", "false", "false", true));
        assertThat(calculation(result, "JacksonException superclass"))
                .isEqualTo(new Calculation(
                        "JacksonException superclass",
                        "String",
                        "java.lang.RuntimeException",
                        "java.lang.RuntimeException",
                        true));
        assertThat(calculation(result, "plain malformed JSON exception"))
                .isEqualTo(new Calculation(
                        "plain malformed JSON exception", "String", UNEXPECTED_END, UNEXPECTED_END, true));
        assertThat(calculation(result, "boot malformed JSON exception"))
                .isEqualTo(new Calculation(
                        "boot malformed JSON exception", "String", UNEXPECTED_END, UNEXPECTED_END, true));
        assertThat(calculation(result, "plain thrown type is a JacksonException"))
                .isEqualTo(new Calculation("plain thrown type is a JacksonException", "Boolean", "true", "true", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations()).hasSize(6);
    }

    @Test
    @Timeout(20)
    void recordsTheSideBySideResultsOnTheMapperAndTheCheckedFactsAsObservedNotes() {
        service.run(Jackson3LabExperiment.DATES);

        List<TraceEvent> events = recorded(2);
        TraceEvent observed = events.get(0);
        assertThat(observed.eventType()).isEqualTo(EventType.NOTE);
        assertThat(observed.layer()).isEqualTo(Layer.SERVICE);
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.className()).isEqualTo(JsonMapper.class.getName());
        assertThat(observed.methodName()).isEqualTo("writeValueAsString");
        assertThat(observed.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(observed.title())
                .isEqualTo(
                        "dates: Jackson 3 writes java.time values as ISO-8601 strings, Jackson 2 wrote numeric timestamps");
        assertThat(observed.explanation()).isNotBlank();
        assertThat(observed.data()).containsOnlyKeys("results");
        List<Map<String, Object>> results = rows(observed, "results");
        assertThat(results).hasSize(3);
        assertThat(results).allSatisfy(row -> assertThat(row).containsOnlyKeys("mapper", "outcome"));
        assertThat(results).extracting(row -> row.get("mapper")).containsExactly("plain", "boot", "jackson2");
        assertThat(results).extracting(row -> row.get("outcome")).containsExactly(ISO_JSON, ISO_JSON, TIMESTAMP_JSON);

        TraceEvent checked = events.get(1);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(Jackson3LabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("dates");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 6 Jackson 3 default facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(rows(checked, "calculations")).hasSize(6).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void eachExperimentNamesTheMethodAndOutcomeItExercised() {
        service.run(Jackson3LabExperiment.PROPERTY_ORDER);
        List<TraceEvent> propertyOrder = recorded(2);
        assertThat(propertyOrder.get(0).className()).isEqualTo(JsonMapper.class.getName());
        assertThat(propertyOrder.get(0).methodName()).isEqualTo("writeValueAsString");
        assertThat(propertyOrder.get(0).title())
                .isEqualTo("property order: plain writes apple,mango,zebra, Jackson 2 writes zebra,apple,mango");
        assertThat(propertyOrder.get(1).methodName()).isEqualTo("propertyOrder");
        assertThat(propertyOrder.get(1).title())
                .isEqualTo("Checked 6 Jackson 3 default facts; 0 differ from the observed results");

        TraceRecorder otherRecorder = mock(TraceRecorder.class);
        Jackson3LabServiceImpl otherService =
                new Jackson3LabServiceImpl(JsonMapper.builder().build(), otherRecorder);
        otherService.run(Jackson3LabExperiment.EXCEPTIONS);
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(otherRecorder, times(2)).record(captor.capture());
        List<TraceEvent> exceptions = captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
        assertThat(exceptions.get(0).className()).isEqualTo(UNEXPECTED_END);
        assertThat(exceptions.get(0).methodName()).isEqualTo("readValue");
        assertThat(exceptions.get(0).title())
                .isEqualTo("malformed JSON throws " + UNEXPECTED_END + ", a subclass of java.lang.RuntimeException");
        assertThat(exceptions.get(0).data()).containsOnlyKeys("results");
        assertThat(rows(exceptions.get(0), "results"))
                .extracting(row -> row.get("mapper"))
                .containsExactly("plain", "boot", "jackson2");
        assertThat(exceptions.get(1).methodName()).isEqualTo("exceptions");
        assertThat(exceptions.get(1).title())
                .isEqualTo("Checked 6 Jackson 3 default facts; 0 differ from the observed results");
        assertThat(rows(exceptions.get(1), "calculations")).hasSize(6);
    }

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> Jackson3LabExperiment.fromSlug("dates-as-timestamps"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Jackson 3 experiment");
    }

    private static Calculation calculation(Jackson3LabResult result, String expression) {
        return result.calculations().stream()
                .filter(calculation -> calculation.expression().equals(expression))
                .findFirst()
                .orElseThrow(() -> new AssertionError("No calculation: " + expression));
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> rows(TraceEvent event, String key) {
        return (List<Map<String, Object>>) event.data().get(key);
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
