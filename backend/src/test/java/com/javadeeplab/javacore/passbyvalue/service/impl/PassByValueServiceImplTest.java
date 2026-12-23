package com.javadeeplab.javacore.passbyvalue.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult;
import com.javadeeplab.javacore.passbyvalue.dto.PassByValueResult.VariableView;
import com.javadeeplab.javacore.passbyvalue.model.Experiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceRecorder;

class PassByValueServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final PassByValueServiceImpl service = new PassByValueServiceImpl(recorder);

    @Test
    void swapLeavesTheCallersVariablesWhereTheyWere() {
        PassByValueResult result = service.run(Experiment.SWAP);

        assertThat(result.callerChanged()).isFalse();
        assertThat(result.after()).isEqualTo(result.before());
    }

    @Test
    void insideSwapTheCopiesAreExchangedAndPointAtTheCallersObjects() {
        service.run(Experiment.SWAP);

        List<TraceEvent> events = recorded();
        TraceEvent exit = events.stream()
                .filter(e -> e.eventType() == EventType.METHOD_EXIT)
                .findFirst()
                .orElseThrow();
        Map<String, String> caller = refs(exit, 0);
        Map<String, String> swap = refs(exit, 1);
        assertThat(swap.get("x")).isEqualTo(caller.get("b"));
        assertThat(swap.get("y")).isEqualTo(caller.get("a"));
        assertThat(events).allSatisfy(e -> assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED));
    }

    @Test
    void mutatingThroughTheParameterIsVisibleToTheCaller() {
        PassByValueResult result = service.run(Experiment.MUTATE);

        assertThat(result.callerChanged()).isTrue();
        assertThat(result.after().getFirst().ref())
                .isEqualTo(result.before().getFirst().ref());
        assertThat(result.after().getFirst().value()).isEqualTo("Grace");
    }

    @Test
    void reassigningTheParameterIsNotVisibleToTheCaller() {
        PassByValueResult result = service.run(Experiment.REASSIGN);

        assertThat(result.callerChanged()).isFalse();
        assertThat(result.after().getFirst().value()).isEqualTo("Ada");
    }

    @Test
    void returningTheNewValuesLetsTheCallerSwap() {
        PassByValueResult result = service.run(Experiment.RETURN_NEW);

        assertThat(result.callerChanged()).isTrue();
        assertThat(result.after())
                .extracting(VariableView::ref)
                .containsExactly(
                        result.before().get(1).ref(), result.before().get(0).ref());
    }

    @SuppressWarnings("unchecked")
    private static Map<String, String> refs(TraceEvent event, int frame) {
        Map<String, Object> memory = (Map<String, Object>) event.data().get("memory");
        List<Map<String, Object>> frames = (List<Map<String, Object>>) memory.get("frames");
        List<Map<String, Object>> variables =
                (List<Map<String, Object>>) frames.get(frame).get("variables");
        return variables.stream()
                .collect(java.util.stream.Collectors.toMap(v -> (String) v.get("name"), v -> (String) v.get("ref")));
    }

    private List<TraceEvent> recorded() {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, atLeastOnce()).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
