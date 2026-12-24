package com.javadeeplab.javacore.equality.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.javacore.equality.dto.EqualityResult;
import com.javadeeplab.javacore.equality.dto.EqualityResult.Calculation;
import com.javadeeplab.javacore.equality.model.EqualityExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class EqualityServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final EqualityServiceImpl service = new EqualityServiceImpl(recorder);

    @ParameterizedTest(name = "{0}: {1} of {2} differ")
    @CsvSource({
        "no-override, 3, 3",
        "equals-only, 3, 4",
        "equals-and-hash-code, 0, 4",
        "record-point, 0, 4",
        "mutable-key, 3, 4",
        "constant-hash-code, 0, 3"
    })
    void eachExperimentCountsTheValuesThatDifferFromTheContract(String slug, int mismatches, int lines) {
        EqualityResult result = service.run(EqualityExperiment.fromSlug(slug));

        assertThat(result.calculations()).hasSize(lines);
        assertThat(result.mismatches()).isEqualTo(mismatches);
    }

    @Test
    void withoutAnOverrideEqualsComparesReferences() {
        EqualityResult result = service.run(EqualityExperiment.NO_OVERRIDE);

        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("false", "2", "false");
        assertThat(result.calculations()).extracting(Calculation::exact).containsExactly(false, false, false);
        assertThat(result.calculations().getFirst().type()).isEqualTo("Boolean");
    }

    @Test
    void equalsAndHashCodeAndARecordAgree() {
        for (EqualityExperiment experiment :
                List.of(EqualityExperiment.EQUALS_AND_HASH_CODE, EqualityExperiment.RECORD_POINT)) {
            EqualityResult result = service.run(experiment);

            assertThat(result.calculations())
                    .extracting(Calculation::value)
                    .containsExactly("true", "true", "1", "true");
            assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        }
    }

    @Test
    void mutatingAKeyLeavesTheObjectInTheSet() {
        EqualityResult result = service.run(EqualityExperiment.MUTABLE_KEY);

        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("false", "false", "1", "true");
        assertThat(result.calculations()).extracting(Calculation::exact).containsExactly(false, false, false, null);
    }

    @Test
    void aConstantHashCodePutsEveryPointInOneBucket() {
        EqualityResult result = service.run(EqualityExperiment.CONSTANT_HASH_CODE);

        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("1000", "true", "1");
        assertThat(result.calculations()).extracting(Calculation::exact).containsExactly(true, true, null);
        assertThat(result.calculations().getLast().type()).isEqualTo("Long");
    }

    @Test
    void theNoteCarriesEveryCalculationAndIsObserved() {
        service.run(EqualityExperiment.EQUALS_ONLY);

        TraceEvent event = recorded();
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("equalsOnly");
        assertThat(event.status()).isEqualTo(TraceStatus.INFO);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calculations =
                (List<Map<String, Object>>) event.data().get("calculations");
        assertThat(calculations).extracting(c -> c.get("value")).containsExactly("true", "false", "2", "false");
    }

    @Test
    void hyphenatedSlugsNameTheMethodThatRan() {
        service.run(EqualityExperiment.EQUALS_AND_HASH_CODE);

        TraceEvent event = recorded();
        assertThat(event.methodName()).isEqualTo("equalsAndHashCode");
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> EqualityExperiment.fromSlug("print-point"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Equality experiment");
    }

    private TraceEvent recorded() {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder).record(captor.capture());
        return captor.getValue().build();
    }
}
