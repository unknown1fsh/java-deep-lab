package com.javadeeplab.modernjava.stream.service.impl;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.javadeeplab.modernjava.stream.dto.StreamResult.Call;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Element;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Pipeline;

/**
 * Records every call a stream stage lambda really receives while a pipeline runs in this JVM. The lambdas of
 * {@link StreamExamples} call {@link #filter}, {@link #map}, {@link #pass}, {@link #buffered} and {@link #emitted}
 * themselves, so the calls in {@code data.pipeline.calls} are observed, never simulated.
 *
 * <p>The source values must be distinct: the recorder maps every value it sees back to its source index, including
 * the values a {@link #map} produces for the stages after it. Reads and writes are single-threaded because the
 * pipelines are sequential streams.
 */
final class PipelineRecorder {

    static final String PASSED = "PASSED";
    static final String DROPPED = "DROPPED";
    static final String MAPPED = "MAPPED";
    static final String BUFFERED = "BUFFERED";
    static final String EMITTED = "EMITTED";

    private final List<String> sourceValues;
    private final Map<Integer, Integer> indexes = new HashMap<>();
    private final List<Call> calls = new ArrayList<>();

    PipelineRecorder(List<Integer> source) {
        this.sourceValues = source.stream().map(String::valueOf).toList();
        for (int i = 0; i < source.size(); i++) {
            Integer value = source.get(i);
            if (indexes.put(value, i) != null) {
                throw new IllegalArgumentException(
                        "Source values must be distinct to trace their element index: " + value);
            }
        }
    }

    /**
     * Records a filter call and returns its answer, so it can sit directly in {@code .filter(n -> rec.filter(...))}.
     *
     * @param passes whether the predicate matched: {@code PASSED} or {@code DROPPED}
     */
    boolean filter(int stageIndex, int value, boolean passes) {
        record(stageIndex, value, passes ? PASSED : DROPPED);
        return passes;
    }

    /**
     * Records a map call with the value the mapping function produced and returns that value, so it can sit
     * directly in {@code .map(n -> rec.map(...))}. Stages after the map resolve {@code output} to the same source
     * element.
     */
    int map(int stageIndex, int input, int output) {
        int index = indexOf(input);
        Integer previous = indexes.put(output, index);
        if (previous != null && previous != index) {
            throw new IllegalArgumentException("Mapped value collides with another element: " + output);
        }
        record(stageIndex, index, output, MAPPED);
        return output;
    }

    /** Records an element that a size-preserving stage such as {@code peek} or {@code limit} let through. */
    void pass(int stageIndex, int value) {
        record(stageIndex, value, PASSED);
    }

    /** Records an element that the stateful {@code sorted()} stage held in its buffer. */
    void buffered(int stageIndex, int value) {
        record(stageIndex, value, BUFFERED);
    }

    /** Records an element that reached the terminal operation and was emitted as its result. */
    void emitted(int stageIndex, int value) {
        record(stageIndex, value, EMITTED);
    }

    /**
     * Builds the observed pipeline.
     *
     * @param stages the stage labels, index 0 being {@code source}
     * @param result the terminal result, or {@code null} when the stream had no terminal operation
     */
    Pipeline pipeline(List<String> stages, Object result) {
        List<Element> elements = new ArrayList<>();
        for (int i = 0; i < sourceValues.size(); i++) {
            elements.add(new Element(i, sourceValues.get(i)));
        }
        Set<Integer> touched = new HashSet<>();
        for (Call call : calls) {
            touched.add(call.elementIndex());
        }
        int untouched = (int) elements.stream()
                .filter(element -> !touched.contains(element.index()))
                .count();
        return new Pipeline(
                List.copyOf(stages),
                List.copyOf(elements),
                List.copyOf(calls),
                result == null ? "" : String.valueOf(result),
                calls.size(),
                untouched);
    }

    private void record(int stageIndex, int value, String outcome) {
        record(stageIndex, indexOf(value), value, outcome);
    }

    private void record(int stageIndex, int elementIndex, int value, String outcome) {
        calls.add(new Call(calls.size() + 1, stageIndex, elementIndex, String.valueOf(value), outcome));
    }

    private int indexOf(int value) {
        Integer index = indexes.get(value);
        if (index == null) {
            throw new IllegalStateException("Value did not come from the source or an earlier stage: " + value);
        }
        return index;
    }
}
