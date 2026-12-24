package com.javadeeplab.collections.arraylist.service.impl;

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
import org.mockito.Mockito;

import com.javadeeplab.collections.arraylist.dto.ArrayListResult;
import com.javadeeplab.collections.arraylist.dto.ArrayListResult.Calculation;
import com.javadeeplab.collections.arraylist.model.ArrayListExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class ArrayListServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final ArrayListServiceImpl service = new ArrayListServiceImpl(recorder);

    @ParameterizedTest(name = "{0}: capacity {1}, size {2}, {3} growths, {4} copied")
    @CsvSource({
        "default-growth, 109, 100, 7, 202",
        "zero-capacity, 13, 10, 7, 25",
        "presized, 100, 100, 0, 0",
        "ensure-capacity, 100, 100, 1, 0",
        "trim-to-size, 10, 10, 8, 212"
    })
    void eachExperimentTracesOneSimulatedNoteAndOneObservedCheck(
            String slug, int capacity, int size, int growths, int copied) {
        ArrayListResult result = service.run(ArrayListExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.capacity()).isEqualTo(capacity);
        assertThat(result.size()).isEqualTo(size);
        assertThat(result.growths()).isEqualTo(growths);
        assertThat(result.copiedElements()).isEqualTo(copied);
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("list.size()", "list.get(" + (size - 1) + ")");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly(String.valueOf(size), String.valueOf(size - 1));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        List<TraceEvent> events = recorded(2);
        TraceEvent modelled = events.getFirst();
        assertThat(modelled.eventType()).isEqualTo(EventType.NOTE);
        assertThat(modelled.layer()).isEqualTo(Layer.SERVICE);
        assertThat(modelled.observationType()).isEqualTo(ObservationType.SIMULATED);
        assertThat(modelled.className()).isEqualTo(ArrayListExamples.class.getName());
        assertThat(modelled.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(modelled.data()).containsKey("calculations");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> modelledLines =
                (List<Map<String, Object>>) modelled.data().get("calculations");
        assertThat(modelledLines).hasSize(growths + 3);
        assertThat(modelledLines.getLast()).containsOnlyKeys("expression", "type", "value", "expected", "exact");
        assertThat(modelledLines.stream()
                        .filter(line -> line.get("expected") != null)
                        .map(line -> line.get("exact")))
                .containsOnly(true);

        TraceEvent check = events.getLast();
        assertThat(check.eventType()).isEqualTo(EventType.NOTE);
        assertThat(check.layer()).isEqualTo(Layer.SERVICE);
        assertThat(check.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(check.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(check.explanation()).isNull();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> checked =
                (List<Map<String, Object>>) check.data().get("calculations");
        assertThat(checked).hasSize(2);
        assertThat(checked.stream().map(line -> line.get("exact"))).containsOnly(true);
    }

    @Test
    void defaultGrowthListsEveryAllocationAndTaughtTotals() {
        ArrayListResult result = service.run(ArrayListExperiment.DEFAULT_GROWTH);

        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("list.size()", "list.get(99)");
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("100", "99");

        List<TraceEvent> events = recorded(2);
        TraceEvent modelled = events.getFirst();
        assertThat(modelled.title()).isEqualTo("Modelled capacity: 7 array allocation(s) and 202 copied elements");
        assertThat(modelled.explanation())
                .contains("1.5")
                .contains("Arrays.copyOf")
                .contains("SIMULATED");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) modelled.data().get("calculations");
        assertThat(lines)
                .extracting(line -> line.get("expression"))
                .containsExactly(
                        "add #1",
                        "add #11",
                        "add #16",
                        "add #23",
                        "add #34",
                        "add #50",
                        "add #74",
                        "final capacity",
                        "allocations",
                        "elements copied");
        assertThat(lines.getFirst()).containsEntry("type", "capacity").containsEntry("value", "0 → 10 (copied 0)");
        assertThat(lines.getFirst().get("expected")).isNull();
        assertThat(lines.get(1)).containsEntry("type", "capacity").containsEntry("value", "10 → 15 (copied 10)");
        assertThat(lines.get(1).get("expected")).isNull();
        assertThat(lines.get(6).get("value")).isEqualTo("73 → 109 (copied 73)");
        assertThat(lines.get(7).get("value")).isEqualTo("109");
        assertThat(lines.get(7).get("expected")).isEqualTo("109");
        assertThat(lines.get(8).get("value")).isEqualTo("7");
        assertThat(lines.get(8).get("expected")).isEqualTo("7");
        assertThat(lines.get(9).get("value")).isEqualTo("202");
        assertThat(lines.get(9).get("expected")).isEqualTo("202");
        assertThat(lines.get(9).get("exact")).isEqualTo(true);

        assertThat(events.getLast().title()).isEqualTo("Checked 2 values on a real ArrayList; 0 differ from the model");
    }

    @Test
    void ensureCapacityShowsTheSingleAllocationBeforeTheFirstAdd() {
        service.run(ArrayListExperiment.ENSURE_CAPACITY);

        List<TraceEvent> events = recorded(2);
        TraceEvent modelled = events.getFirst();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) modelled.data().get("calculations");
        assertThat(lines)
                .extracting(line -> line.get("expression"))
                .containsExactly("ensureCapacity(100)", "final capacity", "allocations", "elements copied");
        assertThat(lines.getFirst().get("value")).isEqualTo("0 → 100 (copied 0)");
        assertThat(lines.get(1).get("value")).isEqualTo("100");
        assertThat(lines.get(2).get("value")).isEqualTo("1");
        assertThat(lines.get(3).get("value")).isEqualTo("0");
    }

    @Test
    void trimToSizeShowsTheShrinkingAllocationAndTheRealListChecks() {
        service.run(ArrayListExperiment.TRIM_TO_SIZE);

        List<TraceEvent> events = recorded(2);
        TraceEvent modelled = events.getFirst();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) modelled.data().get("calculations");
        assertThat(lines).hasSize(11);
        assertThat(lines.get(0).get("value")).isEqualTo("0 → 10 (copied 0)");
        assertThat(lines.get(6).get("value")).isEqualTo("73 → 109 (copied 73)");
        assertThat(lines.get(7).get("expression")).isEqualTo("trimToSize()");
        assertThat(lines.get(7).get("value")).isEqualTo("109 → 10 (copied 10)");
        assertThat(lines.get(8).get("value")).isEqualTo("10");
        assertThat(lines.get(9).get("value")).isEqualTo("8");
        assertThat(lines.get(10).get("value")).isEqualTo("212");
        assertThat(lines.get(10).get("expected")).isEqualTo("212");

        assertThat(events.getLast().title()).isEqualTo("Checked 2 values on a real ArrayList; 0 differ from the model");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> checked =
                (List<Map<String, Object>>) events.getLast().data().get("calculations");
        assertThat(checked).extracting(line -> line.get("expected")).containsExactly("10", "9");
    }

    @Test
    void zeroCapacityShowsSevenAllocationsAnd25Copies() {
        service.run(ArrayListExperiment.ZERO_CAPACITY);

        List<TraceEvent> events = recorded(2);
        TraceEvent modelled = events.getFirst();
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) modelled.data().get("calculations");
        assertThat(lines)
                .extracting(line -> line.get("value"))
                .containsExactly(
                        "0 → 1 (copied 0)",
                        "1 → 2 (copied 1)",
                        "2 → 3 (copied 2)",
                        "3 → 4 (copied 3)",
                        "4 → 6 (copied 4)",
                        "6 → 9 (copied 6)",
                        "9 → 13 (copied 9)",
                        "13",
                        "7",
                        "25");
    }

    @Test
    void presizedHasNoAllocationLinesOnlyTheTotals() {
        service.run(ArrayListExperiment.PRESIZED);

        List<TraceEvent> events = recorded(2);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) events.getFirst().data().get("calculations");
        assertThat(lines)
                .extracting(line -> line.get("expression"))
                .containsExactly("final capacity", "allocations", "elements copied");
        assertThat(lines).extracting(line -> line.get("value")).containsExactly("100", "0", "0");
        assertThat(lines).extracting(line -> line.get("exact")).containsOnly(true);
    }

    @Test
    void hyphenatedSlugsNameTheMethodThatRan() {
        service.run(ArrayListExperiment.DEFAULT_GROWTH);

        List<TraceEvent> events = recorded(2);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.methodName()).isEqualTo("defaultGrowth");
            assertThat(event.className()).isEqualTo(ArrayListExamples.class.getName());
        });
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> ArrayListExperiment.fromSlug("linked-list"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("ArrayList experiment");
    }

    private List<TraceEvent> recorded(int times) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, Mockito.times(times)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
