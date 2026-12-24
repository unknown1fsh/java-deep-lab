package com.javadeeplab.modernjava.stream.service.impl;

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

import com.javadeeplab.modernjava.stream.dto.StreamResult;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Calculation;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Call;
import com.javadeeplab.modernjava.stream.model.StreamExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class StreamServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final StreamServiceImpl service = new StreamServiceImpl(recorder);

    @Test
    void lazyNoTerminalRunsNoLambdaAndLeavesEveryElementUntouched() {
        StreamResult result = service.run(StreamExperiment.LAZY_NO_TERMINAL);

        assertThat(result.experiment()).isEqualTo("lazy-no-terminal");
        assertThat(result.pipelines()).hasSize(1);
        StreamResult.Pipeline pipeline = result.pipelines().getFirst();
        assertThat(pipeline.stages()).containsExactly("source", "filter(n % 2 == 0)", "map(n * 10)");
        assertThat(pipeline.calls()).isEmpty();
        assertThat(pipeline.totalCalls()).isZero();
        assertThat(pipeline.untouchedElements()).isEqualTo(8);
        assertThat(pipeline.result()).isEmpty();
        assertThat(pipeline.elements()).hasSize(8);

        List<TraceEvent> events = recorded(2);
        TraceEvent observed = events.getFirst();
        assertThat(observed.eventType()).isEqualTo(EventType.NOTE);
        assertThat(observed.layer()).isEqualTo(Layer.SERVICE);
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.className()).isEqualTo(StreamExamples.class.getName());
        assertThat(observed.methodName()).isEqualTo("lazyNoTerminal");
        assertThat(observed.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(observed.data()).containsKey("pipeline");
        assertThat(observed.data()).doesNotContainKey("calculations");
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("lambda calls", "untouched elements");
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("0", "8");
        assertThat(result.calculations())
                .filteredOn(c -> c.expression().equals("lambda calls"))
                .containsExactly(new Calculation("lambda calls", "Integer", "0", "0", true));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        TraceEvent checked = events.getLast();
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(checked.title()).isEqualTo("Checked 2 pipeline facts; 0 differ from the observed calls");
    }

    @Test
    void verticalOrderInterleavesFilterAndMapForEachElement() {
        StreamResult result = service.run(StreamExperiment.VERTICAL_ORDER);

        StreamResult.Pipeline pipeline = result.pipelines().getFirst();
        assertThat(pipeline.stages()).containsExactly("source", "filter(n % 2 == 0)", "map(n * 10)", "toList()");
        assertThat(pipeline.result()).isEqualTo("[20, 40, 60, 80]");
        assertThat(pipeline.totalCalls()).isEqualTo(12);
        assertThat(pipeline.untouchedElements()).isZero();
        assertThat(pipeline.calls())
                .containsExactly(
                        new Call(1, 1, 0, "1", "DROPPED"),
                        new Call(2, 1, 1, "2", "PASSED"),
                        new Call(3, 2, 1, "20", "MAPPED"),
                        new Call(4, 1, 2, "3", "DROPPED"),
                        new Call(5, 1, 3, "4", "PASSED"),
                        new Call(6, 2, 3, "40", "MAPPED"),
                        new Call(7, 1, 4, "5", "DROPPED"),
                        new Call(8, 1, 5, "6", "PASSED"),
                        new Call(9, 2, 5, "60", "MAPPED"),
                        new Call(10, 1, 6, "7", "DROPPED"),
                        new Call(11, 1, 7, "8", "PASSED"),
                        new Call(12, 2, 7, "80", "MAPPED"));
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("lambda calls", "filter calls", "map calls", "result");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly("12", "8", "4", "[20, 40, 60, 80]");

        List<TraceEvent> events = recorded(2);
        TraceEvent observed = events.getFirst();
        assertThat(observed.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(observed.methodName()).isEqualTo("verticalOrder");
        @SuppressWarnings("unchecked")
        Map<String, Object> data = (Map<String, Object>) observed.data().get("pipeline");
        assertThat(data).containsOnlyKeys("stages", "elements", "calls", "result", "totalCalls", "untouchedElements");
        assertThat(data.get("stages")).isEqualTo(pipeline.stages());
        assertThat(data.get("result")).isEqualTo("[20, 40, 60, 80]");
        assertThat(data.get("totalCalls")).isEqualTo(12);
        assertThat(data.get("untouchedElements")).isEqualTo(0);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> calls = (List<Map<String, Object>>) data.get("calls");
        assertThat(calls.getFirst())
                .containsEntry("seq", 1)
                .containsEntry("stageIndex", 1)
                .containsEntry("elementIndex", 0)
                .containsEntry("value", "1")
                .containsEntry("outcome", "DROPPED");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> elements = (List<Map<String, Object>>) data.get("elements");
        assertThat(elements.getFirst()).containsEntry("index", 0).containsEntry("value", "1");
    }

    @Test
    void shortCircuitLimitLeavesFourElementsUntouched() {
        StreamResult result = service.run(StreamExperiment.SHORT_CIRCUIT_LIMIT);

        StreamResult.Pipeline pipeline = result.pipelines().getFirst();
        assertThat(pipeline.stages())
                .containsExactly("source", "filter(n % 2 == 0)", "map(n * 10)", "limit(2)", "toList()");
        assertThat(pipeline.untouchedElements()).isEqualTo(4);
        assertThat(pipeline.result()).isEqualTo("[20, 40]");
        assertThat(pipeline.totalCalls()).isEqualTo(8);
        assertThat(pipeline.calls()).extracting(Call::elementIndex).containsOnly(0, 1, 2, 3);
        assertThat(pipeline.calls())
                .containsExactly(
                        new Call(1, 1, 0, "1", "DROPPED"),
                        new Call(2, 1, 1, "2", "PASSED"),
                        new Call(3, 2, 1, "20", "MAPPED"),
                        new Call(4, 3, 1, "20", "PASSED"),
                        new Call(5, 1, 2, "3", "DROPPED"),
                        new Call(6, 1, 3, "4", "PASSED"),
                        new Call(7, 2, 3, "40", "MAPPED"),
                        new Call(8, 3, 3, "40", "PASSED"));
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly("filter calls", "map calls", "untouched elements", "result");
        assertThat(result.calculations()).extracting(Calculation::value).containsExactly("4", "2", "4", "[20, 40]");
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
    }

    @Test
    void sortedBarrierRunsEveryPeekBeforeTheFirstMap() {
        StreamResult result = service.run(StreamExperiment.SORTED_BARRIER);

        StreamResult.Pipeline pipeline = result.pipelines().getFirst();
        assertThat(pipeline.stages()).containsExactly("source", "peek", "sorted()", "map(n * 10)", "toList()");
        assertThat(pipeline.elements())
                .extracting(StreamResult.Element::value)
                .containsExactly("5", "3", "8", "1", "4");
        assertThat(pipeline.result()).isEqualTo("[10, 30, 40, 50, 80]");
        assertThat(pipeline.totalCalls()).isEqualTo(15);
        assertThat(pipeline.untouchedElements()).isZero();

        List<Call> peeks = pipeline.calls().stream()
                .filter(call -> call.outcome().equals("PASSED"))
                .toList();
        List<Call> buffered = pipeline.calls().stream()
                .filter(call -> call.outcome().equals("BUFFERED"))
                .toList();
        List<Call> mapped = pipeline.calls().stream()
                .filter(call -> call.outcome().equals("MAPPED"))
                .toList();
        assertThat(peeks).hasSize(5);
        assertThat(buffered).hasSize(5);
        assertThat(mapped).hasSize(5);
        assertThat(peeks).extracting(Call::value).containsExactly("5", "3", "8", "1", "4");
        int firstMapSeq = mapped.getFirst().seq();
        assertThat(peeks).allSatisfy(call -> assertThat(call.seq()).isLessThan(firstMapSeq));
        assertThat(buffered).allSatisfy(call -> assertThat(call.seq()).isLessThan(firstMapSeq));
        assertThat(mapped).extracting(Call::value).containsExactly("10", "30", "40", "50", "80");
        assertThat(mapped).extracting(Call::elementIndex).containsExactly(3, 1, 4, 0, 2);
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "peek calls",
                        "sorted buffered",
                        "map calls",
                        "all peek calls before the first map call",
                        "result");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly("5", "5", "5", "true", "[10, 30, 40, 50, 80]");
    }

    @Test
    void findFirstStopsAfterFourFilterCallsWhileCountRunsAllEight() {
        StreamResult result = service.run(StreamExperiment.FIND_FIRST_VS_COUNT);

        assertThat(result.pipelines()).hasSize(2);
        StreamResult.Pipeline findFirst = result.pipelines().get(0);
        assertThat(findFirst.stages()).containsExactly("source", "filter(n > 3)", "findFirst()");
        assertThat(findFirst.calls())
                .containsExactly(
                        new Call(1, 1, 0, "1", "DROPPED"),
                        new Call(2, 1, 1, "2", "DROPPED"),
                        new Call(3, 1, 2, "3", "DROPPED"),
                        new Call(4, 1, 3, "4", "PASSED"),
                        new Call(5, 2, 3, "4", "EMITTED"));
        assertThat(findFirst.calls().stream()
                        .filter(call -> call.outcome().equals("PASSED")
                                || call.outcome().equals("DROPPED"))
                        .count())
                .isEqualTo(4);
        assertThat(findFirst.result()).isEqualTo("4");
        assertThat(findFirst.untouchedElements()).isEqualTo(4);

        StreamResult.Pipeline count = result.pipelines().get(1);
        assertThat(count.stages()).containsExactly("source", "filter(n > 3)", "count()");
        assertThat(count.calls()).hasSize(8);
        assertThat(count.calls().stream()
                        .filter(call -> call.outcome().equals("DROPPED"))
                        .count())
                .isEqualTo(3);
        assertThat(count.calls().stream()
                        .filter(call -> call.outcome().equals("PASSED"))
                        .count())
                .isEqualTo(5);
        assertThat(count.totalCalls()).isEqualTo(8);
        assertThat(count.result()).isEqualTo("5");
        assertThat(count.untouchedElements()).isZero();

        List<TraceEvent> events = recorded(3);
        StreamResult.Pipeline observedFirst = result.pipelines().get(0);
        assertThat(events.get(0).observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(events.get(0).explanation()).isNull();
        assertThat(events.get(0).data()).containsKey("pipeline");
        assertThat(events.get(1).observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(events.get(1).explanation()).isNotNull().contains("count()");
        assertThat(events.get(1).data()).containsKey("pipeline");
        assertThat(events.get(1).data()).doesNotContainKey("calculations");
        assertThat(events.get(2).data()).containsOnlyKeys("calculations");
        assertThat(observedFirst.calls()).hasSize(5);

        assertThat(result.calculations())
                .extracting(Calculation::expression)
                .containsExactly(
                        "filter calls (findFirst)",
                        "emitted (findFirst)",
                        "untouched elements (findFirst)",
                        "findFirst result",
                        "filter calls (count)",
                        "untouched elements (count)",
                        "count result");
        assertThat(result.calculations())
                .extracting(Calculation::value)
                .containsExactly("4", "1", "4", "4", "8", "0", "5");
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);
    }

    @ParameterizedTest(name = "{0} records {1} pipeline note(s)")
    @CsvSource({
        "lazy-no-terminal, 1",
        "vertical-order, 1",
        "short-circuit-limit, 1",
        "sorted-barrier, 1",
        "find-first-vs-count, 2"
    })
    void everyExperimentRecordsObservedPipelinesAndAFinalObservedCheck(String slug, int pipelineNotes) {
        StreamResult result = service.run(StreamExperiment.fromSlug(slug));

        assertThat(result.experiment()).isEqualTo(slug);
        assertThat(result.pipelines()).hasSize(pipelineNotes);
        assertThat(result.calculations()).isNotEmpty();
        assertThat(result.calculations()).extracting(Calculation::exact).containsOnly(true);

        List<TraceEvent> events = recorded(pipelineNotes + 1);
        assertThat(events).allSatisfy(event -> {
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(StreamExamples.class.getName());
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
        });
        assertThat(events.subList(0, pipelineNotes)).allSatisfy(event -> {
            assertThat(event.data()).containsOnlyKeys("pipeline");
        });
        TraceEvent check = events.getLast();
        assertThat(check.data()).containsOnlyKeys("calculations");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines =
                (List<Map<String, Object>>) check.data().get("calculations");
        assertThat(lines).hasSize(result.calculations().size());
        assertThat(lines.stream().filter(line -> line.get("expected") != null).map(line -> line.get("exact")))
                .containsOnly(true);
        assertThat(lines.getLast()).containsOnlyKeys("expression", "type", "value", "expected", "exact");
    }

    @Test
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> StreamExperiment.fromSlug("parallel-streams"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Stream experiment");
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
