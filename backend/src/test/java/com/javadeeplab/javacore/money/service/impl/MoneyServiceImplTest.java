package com.javadeeplab.javacore.money.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.javacore.money.dto.MoneyResult;
import com.javadeeplab.javacore.money.dto.MoneyResult.Calculation;
import com.javadeeplab.javacore.money.model.MoneyExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class MoneyServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final MoneyServiceImpl service = new MoneyServiceImpl(recorder);

    @ParameterizedTest(name = "{0}: {1} of {2} differ")
    @CsvSource({
        "double-sum, 2, 2",
        "double-loop, 2, 2",
        "bigdecimal-from-double, 2, 2",
        "bigdecimal-from-string, 0, 3",
        "equals-vs-compare-to, 2, 3",
        "divide-non-terminating, 1, 1",
        "divide-with-scale, 0, 2",
        "rounding-bias, 1, 3"
    })
    void eachExperimentCountsTheValuesThatDifferFromTheExpectedAmount(String slug, int mismatches, int lines) {
        MoneyResult result = service.run(MoneyExperiment.fromSlug(slug));

        assertThat(result.calculations()).hasSize(lines);
        assertThat(result.mismatches()).isEqualTo(mismatches);
    }

    @Test
    void doubleSumIsMeasuredInThisJvm() {
        MoneyResult result = service.run(MoneyExperiment.DOUBLE_SUM);

        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly(String.valueOf(0.1 + 0.2), "false");
        assertThat(result.calculations().getFirst().type()).isEqualTo("Double");
    }

    @Test
    void halfEvenKeepsTheTotalWhileHalfUpDrifts() {
        MoneyResult result = service.run(MoneyExperiment.ROUNDING_BIAS);

        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("0.560", "0.58", "0.56");
        assertThat(result.calculations()).extracting(Calculation::exact).containsExactly(null, false, true);
    }

    @Test
    void aDivisionWithoutRoundingReportsTheExceptionNotA500() {
        Calculation line = service.run(MoneyExperiment.DIVIDE_NON_TERMINATING)
                .calculations()
                .getFirst();

        assertThat(line.type()).isEqualTo("ArithmeticException");
        assertThat(line.value()).startsWith("Non-terminating decimal expansion");
        assertThat(line.exact()).isFalse();
    }

    @Test
    void theNoteCarriesEveryCalculationAndIsObserved() {
        service.run(MoneyExperiment.EQUALS_VS_COMPARE_TO);

        TraceEvent event = recorded();
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.methodName()).isEqualTo("equalsVsCompareTo");
        assertThat(event.status()).isEqualTo(TraceStatus.INFO);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calculations =
                (List<Map<String, Object>>) event.data().get("calculations");
        assertThat(calculations).extracting(c -> c.get("value")).containsExactly("false", "true", "2");
    }

    @Test
    void bigDecimalSlugsNameTheMethodThatRan() {
        service.run(MoneyExperiment.BIGDECIMAL_FROM_STRING);

        TraceEvent event = recorded();
        assertThat(event.methodName()).isEqualTo("bigDecimalFromString");
        assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
    }

    private TraceEvent recorded() {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder).record(captor.capture());
        return captor.getValue().build();
    }
}
