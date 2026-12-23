package com.javadeeplab.javacore.identity.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.javacore.identity.dto.IdentityResult;
import com.javadeeplab.javacore.identity.model.IdentityExperiment;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.service.TraceRecorder;

class IdentityServiceImplTest {

    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final IdentityServiceImpl service = new IdentityServiceImpl(recorder);

    @ParameterizedTest(name = "{0}: == is {1}")
    @CsvSource({
        "two-literals, true",
        "new-string, false",
        "intern, true",
        "compile-time-concat, true",
        "runtime-concat, false",
        "integer-127, true"
    })
    void eachExperimentReportsTheJvmsAnswerToDoubleEquals(String slug, boolean sameReference) {
        IdentityResult result = service.run(IdentityExperiment.fromSlug(slug));

        assertThat(result.sameReference()).isEqualTo(sameReference);
        assertThat(result.equal()).isTrue();
        assertThat(result.left().ref().equals(result.right().ref())).isEqualTo(sameReference);
    }

    @Test
    void integer128IsMeasuredInThisJvmNotAssumed() {
        Integer left = 128;
        Integer right = 128;
        boolean expected = left == right;

        IdentityResult result = service.run(IdentityExperiment.INTEGER_128);

        assertThat(result.sameReference()).isEqualTo(expected);
        assertThat(result.equal()).isTrue();
        assertThat(result.left().type()).isEqualTo("Integer");
    }

    @Test
    void newStringRecordsTwoHeapObjectsAndTheComparison() {
        service.run(IdentityExperiment.NEW_STRING);

        List<TraceEvent> events = recorded();
        assertThat(events).extracting(TraceEvent::eventType).containsExactly(EventType.NOTE, EventType.NOTE);
        assertThat(events).allSatisfy(e -> {
            assertThat(e.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(e.methodName()).isEqualTo("newString");
        });
        assertThat(objects(events.getFirst())).hasSize(2);
        assertThat(events.get(1).data().get("comparison")).isEqualTo(Map.of("sameReference", false, "equal", true));
    }

    @Test
    void sharedObjectsAppearOnceOnTheHeap() {
        service.run(IdentityExperiment.TWO_LITERALS);

        assertThat(objects(recorded().getFirst())).hasSize(1);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> objects(TraceEvent event) {
        Map<String, Object> memory = (Map<String, Object>) event.data().get("memory");
        return (List<Object>) memory.get("objects");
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
