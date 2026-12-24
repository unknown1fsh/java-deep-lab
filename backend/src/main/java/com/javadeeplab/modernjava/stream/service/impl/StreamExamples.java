package com.javadeeplab.modernjava.stream.service.impl;

import java.util.List;
import java.util.Optional;

import com.javadeeplab.modernjava.stream.dto.StreamResult;

/**
 * The stream pipelines each experiment really runs, kept short so the source panel can show them whole. The stage
 * lambdas call a {@link PipelineRecorder}, so every call in the pipeline view was observed while the stream ran;
 * the expected numbers only live in {@link StreamServiceImpl}.
 */
final class StreamExamples {

    /** The source of every experiment except {@code sorted-barrier}. */
    static final List<Integer> SOURCE = List.of(1, 2, 3, 4, 5, 6, 7, 8);

    /** The unsorted source of {@code sorted-barrier}. */
    static final List<Integer> SORTED_SOURCE = List.of(5, 3, 8, 1, 4);

    private StreamExamples() {}

    /** BREAK: no terminal operation, so the lazy stream never pulls an element and no lambda runs. */
    static StreamResult.Pipeline lazyNoTerminal() {
        PipelineRecorder rec = new PipelineRecorder(SOURCE);
        SOURCE.stream().filter(n -> rec.filter(1, n, n % 2 == 0)).map(n -> rec.map(2, n, n * 10));
        return rec.pipeline(List.of("source", "filter(n % 2 == 0)", "map(n * 10)"), null);
    }

    /** HAPPY: each element goes down the whole chain before the next source element is pulled. */
    static StreamResult.Pipeline verticalOrder() {
        PipelineRecorder rec = new PipelineRecorder(SOURCE);
        List<Integer> result = SOURCE.stream()
                .filter(n -> rec.filter(1, n, n % 2 == 0))
                .map(n -> rec.map(2, n, n * 10))
                .toList();
        return rec.pipeline(List.of("source", "filter(n % 2 == 0)", "map(n * 10)", "toList()"), result);
    }

    /** COMPARE: {@code limit(2)} stops the pipeline after the second element, so 5, 6, 7 and 8 are never pulled. */
    static StreamResult.Pipeline shortCircuitLimit() {
        PipelineRecorder rec = new PipelineRecorder(SOURCE);
        List<Integer> result = SOURCE.stream()
                .filter(n -> rec.filter(1, n, n % 2 == 0))
                .map(n -> rec.map(2, n, n * 10))
                .peek(n -> rec.pass(3, n))
                .limit(2)
                .toList();
        return rec.pipeline(List.of("source", "filter(n % 2 == 0)", "map(n * 10)", "limit(2)", "toList()"), result);
    }

    /** BREAK: {@code sorted()} buffers every element first, so every peek call finishes before the first map call. */
    static StreamResult.Pipeline sortedBarrier() {
        PipelineRecorder rec = new PipelineRecorder(SORTED_SOURCE);
        List<Integer> result = SORTED_SOURCE.stream()
                .peek(n -> rec.pass(1, n))
                .peek(n -> rec.buffered(2, n))
                .sorted()
                .map(n -> rec.map(3, n, n * 10))
                .toList();
        return rec.pipeline(List.of("source", "peek", "sorted()", "map(n * 10)", "toList()"), result);
    }

    /**
     * COMPARE: {@code filter(n > 3).findFirst()} stops at element 4 after 4 filter calls; the same filter with
     * {@code count()} cannot be skipped because filter changes the size, so it pulls all 8 elements.
     */
    static List<StreamResult.Pipeline> findFirstVsCount() {
        PipelineRecorder firstRec = new PipelineRecorder(SOURCE);
        Optional<Integer> first =
                SOURCE.stream().filter(n -> firstRec.filter(1, n, n > 3)).findFirst();
        first.ifPresent(n -> firstRec.emitted(2, n));
        StreamResult.Pipeline findFirst =
                firstRec.pipeline(List.of("source", "filter(n > 3)", "findFirst()"), first.orElseThrow());

        PipelineRecorder countRec = new PipelineRecorder(SOURCE);
        long count = SOURCE.stream().filter(n -> countRec.filter(1, n, n > 3)).count();
        StreamResult.Pipeline counted = countRec.pipeline(List.of("source", "filter(n > 3)", "count()"), count);
        return List.of(findFirst, counted);
    }
}
