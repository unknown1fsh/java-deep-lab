package com.javadeeplab.modernjava.stream.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

import com.javadeeplab.modernjava.stream.dto.StreamResult.Call;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Element;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Pipeline;

class PipelineRecorderTest {

    @Test
    void recordsFilterMapPassBufferedAndEmittedCallsInSequenceOrder() {
        PipelineRecorder recorder = new PipelineRecorder(List.of(5, 3, 8));

        assertThat(recorder.filter(1, 5, false)).isFalse();
        assertThat(recorder.filter(1, 3, true)).isTrue();
        assertThat(recorder.map(2, 3, 30)).isEqualTo(30);
        recorder.pass(3, 30);
        recorder.buffered(4, 8);
        recorder.emitted(5, 3);

        Pipeline pipeline = recorder.pipeline(List.of("source", "filter", "map", "limit", "sorted", "findFirst"), null);

        assertThat(pipeline.calls())
                .containsExactly(
                        new Call(1, 1, 0, "5", "DROPPED"),
                        new Call(2, 1, 1, "3", "PASSED"),
                        new Call(3, 2, 1, "30", "MAPPED"),
                        new Call(4, 3, 1, "30", "PASSED"),
                        new Call(5, 4, 2, "8", "BUFFERED"),
                        new Call(6, 5, 1, "3", "EMITTED"));
        assertThat(pipeline.stages()).containsExactly("source", "filter", "map", "limit", "sorted", "findFirst");
        assertThat(pipeline.totalCalls()).isEqualTo(6);
        assertThat(pipeline.result()).isEmpty();
    }

    @Test
    void elementsListEverySourceValueAndUntouchedCountsTheUnseenOnes() {
        PipelineRecorder recorder = new PipelineRecorder(List.of(1, 2, 3, 4));
        recorder.filter(1, 1, false);
        recorder.filter(1, 2, true);
        recorder.emitted(2, 2);

        Pipeline pipeline = recorder.pipeline(List.of("source", "filter", "toList"), List.of(2));

        assertThat(pipeline.elements())
                .containsExactly(new Element(0, "1"), new Element(1, "2"), new Element(2, "3"), new Element(3, "4"));
        assertThat(pipeline.untouchedElements()).isEqualTo(2);
        assertThat(pipeline.result()).isEqualTo("[2]");
    }

    @Test
    void aPipelineWithoutCallsLeavesEveryElementUntouched() {
        PipelineRecorder recorder = new PipelineRecorder(List.of(1, 2, 3));

        Pipeline pipeline = recorder.pipeline(List.of("source", "filter"), null);

        assertThat(pipeline.calls()).isEmpty();
        assertThat(pipeline.totalCalls()).isZero();
        assertThat(pipeline.untouchedElements()).isEqualTo(3);
        assertThat(pipeline.result()).isEmpty();
    }

    @Test
    void sourceValuesMustBeDistinct() {
        assertThatThrownBy(() -> new PipelineRecorder(List.of(1, 2, 1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("distinct");
    }

    @Test
    void aMappedValueCollidingWithAnotherElementIsRejected() {
        PipelineRecorder recorder = new PipelineRecorder(List.of(1, 2));

        assertThatThrownBy(() -> recorder.map(1, 1, 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("collides");
    }

    @Test
    void aValueThatDidNotComeFromThePipelineIsRejected() {
        PipelineRecorder recorder = new PipelineRecorder(List.of(1, 2));

        assertThatThrownBy(() -> recorder.pass(1, 99))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("99");
    }
}
