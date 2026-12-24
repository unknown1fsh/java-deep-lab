package com.javadeeplab.modernjava.stream.dto;

import java.util.List;

/**
 * What one stream experiment observed while its pipeline really ran in this JVM: the calls each stage lambda
 * received, the elements it produced and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param pipelines the observed pipeline of the experiment; two for {@code find-first-vs-count}
 * @param calculations the facts checked against the observed calls
 */
public record StreamResult(String experiment, List<Pipeline> pipelines, List<Calculation> calculations) {

    /**
     * One run of a stream pipeline, serialized into {@code data.pipeline}.
     *
     * @param stages the stage labels; index 0 is always {@code source}
     * @param elements the source elements in order, each with its 0-based index
     * @param calls every call a stage lambda received, in real global order
     * @param result the terminal operation's result as {@code String.valueOf} prints it, or empty when there is no
     *     terminal operation
     * @param totalCalls {@code calls.size()}
     * @param untouchedElements how many source elements no stage ever received
     */
    public record Pipeline(
            List<String> stages,
            List<Element> elements,
            List<Call> calls,
            String result,
            int totalCalls,
            int untouchedElements) {}

    /** One source element and its 0-based index in the source list. */
    public record Element(int index, String value) {}

    /**
     * One observed stage call.
     *
     * @param seq the real global call order, starting at 1
     * @param stageIndex index into {@link Pipeline#stages()}; 0 is the source, which is never called
     * @param elementIndex the source index of the element the call received
     * @param value the element as the stage saw it (the mapped value for {@code MAPPED})
     * @param outcome {@code PASSED}, {@code DROPPED}, {@code MAPPED}, {@code BUFFERED} or {@code EMITTED}
     */
    public record Call(int seq, int stageIndex, int elementIndex, String value, String outcome) {}

    /**
     * One expression and its observed value.
     *
     * @param type the simple name of the value's class: {@code Integer}, {@code Boolean} or {@code String}
     * @param value the observed value as {@code String.valueOf} prints it
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
