package com.javadeeplab.modernjava.stream.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.modernjava.stream.dto.StreamResult;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Calculation;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Call;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Element;
import com.javadeeplab.modernjava.stream.dto.StreamResult.Pipeline;
import com.javadeeplab.modernjava.stream.model.StreamExperiment;
import com.javadeeplab.modernjava.stream.service.StreamService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment as a real Java Stream pipeline through {@link StreamExamples} and records one {@code OBSERVED}
 * note per pipeline with the calls its stage lambdas received in {@code data.pipeline}; {@code find-first-vs-count}
 * records two pipelines in two notes. A final {@code OBSERVED} note puts the taught facts in
 * {@code data.calculations} and marks any value that differs from the observed calls.
 */
@Service
public class StreamServiceImpl implements StreamService {

    private static final String CLASS_NAME = StreamExamples.class.getName();

    private final TraceRecorder recorder;

    public StreamServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public StreamResult run(StreamExperiment experiment) {
        String slug = experiment.slug();
        String methodName = methodName(slug);
        String explanation = TraceText.get("mj01." + slug + ".explanation");
        List<Pipeline> pipelines = pipelines(experiment);

        for (int i = 0; i < pipelines.size(); i++) {
            Pipeline pipeline = pipelines.get(i);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("pipeline", asMap(pipeline));
            recorder.record(TraceRecorder.event(
                            EventType.NOTE,
                            Layer.SERVICE,
                            TraceText.get("mj01.pipeline.title", pipeline.totalCalls(), pipeline.untouchedElements()))
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(i == pipelines.size() - 1 ? explanation : null)
                    .status(TraceStatus.SUCCESS)
                    .data(data));
        }

        List<Calculation> calculations = calculations(experiment, pipelines);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("mj01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(StreamServiceImpl::asMap).toList())));
        return new StreamResult(slug, pipelines, calculations);
    }

    private static List<Pipeline> pipelines(StreamExperiment experiment) {
        return switch (experiment) {
            case LAZY_NO_TERMINAL -> List.of(StreamExamples.lazyNoTerminal());
            case VERTICAL_ORDER -> List.of(StreamExamples.verticalOrder());
            case SHORT_CIRCUIT_LIMIT -> List.of(StreamExamples.shortCircuitLimit());
            case SORTED_BARRIER -> List.of(StreamExamples.sortedBarrier());
            case FIND_FIRST_VS_COUNT -> StreamExamples.findFirstVsCount();
        };
    }

    /** The facts the lesson teaches, checked against the calls the lambdas really received. */
    private static List<Calculation> calculations(StreamExperiment experiment, List<Pipeline> pipelines) {
        Pipeline pipeline = pipelines.getFirst();
        return switch (experiment) {
            case LAZY_NO_TERMINAL ->
                List.of(
                        integer("lambda calls", pipeline.totalCalls(), 0),
                        integer("untouched elements", pipeline.untouchedElements(), 8));
            case VERTICAL_ORDER ->
                List.of(
                        integer("lambda calls", pipeline.totalCalls(), 12),
                        integer("filter calls", filterCalls(pipeline), 8),
                        integer("map calls", callsWithOutcome(pipeline, PipelineRecorder.MAPPED), 4),
                        text("result", pipeline.result(), "[20, 40, 60, 80]"));
            case SHORT_CIRCUIT_LIMIT ->
                List.of(
                        integer("filter calls", filterCalls(pipeline), 4),
                        integer("map calls", callsWithOutcome(pipeline, PipelineRecorder.MAPPED), 2),
                        integer("untouched elements", pipeline.untouchedElements(), 4),
                        text("result", pipeline.result(), "[20, 40]"));
            case SORTED_BARRIER ->
                List.of(
                        integer("peek calls", callsWithOutcome(pipeline, PipelineRecorder.PASSED), 5),
                        integer("sorted buffered", callsWithOutcome(pipeline, PipelineRecorder.BUFFERED), 5),
                        integer("map calls", callsWithOutcome(pipeline, PipelineRecorder.MAPPED), 5),
                        bool("all peek calls before the first map call", allPeeksBeforeFirstMap(pipeline), true),
                        text("result", pipeline.result(), "[10, 30, 40, 50, 80]"));
            case FIND_FIRST_VS_COUNT -> {
                Pipeline findFirst = pipelines.get(0);
                Pipeline count = pipelines.get(1);
                yield List.of(
                        integer("filter calls (findFirst)", filterCalls(findFirst), 4),
                        integer("emitted (findFirst)", callsWithOutcome(findFirst, PipelineRecorder.EMITTED), 1),
                        integer("untouched elements (findFirst)", findFirst.untouchedElements(), 4),
                        text("findFirst result", findFirst.result(), "4"),
                        integer("filter calls (count)", filterCalls(count), 8),
                        integer("untouched elements (count)", count.untouchedElements(), 0),
                        text("count result", count.result(), "5"));
            }
        };
    }

    /** Calls that reached the filter stage; a {@code limit} that lets an element through also records PASSED. */
    private static int filterCalls(Pipeline pipeline) {
        return (int) pipeline.calls().stream()
                .filter(call -> pipeline.stages().get(call.stageIndex()).startsWith("filter"))
                .filter(call -> call.outcome().equals(PipelineRecorder.PASSED)
                        || call.outcome().equals(PipelineRecorder.DROPPED))
                .count();
    }

    private static int callsWithOutcome(Pipeline pipeline, String outcome) {
        return (int) pipeline.calls().stream()
                .filter(call -> call.outcome().equals(outcome))
                .count();
    }

    /** True when no map call was recorded before the last peek call that let an element through. */
    private static boolean allPeeksBeforeFirstMap(Pipeline pipeline) {
        int lastPeek = 0;
        int firstMap = Integer.MAX_VALUE;
        for (Call call : pipeline.calls()) {
            if (call.outcome().equals(PipelineRecorder.PASSED)) {
                lastPeek = call.seq();
            } else if (call.outcome().equals(PipelineRecorder.MAPPED) && firstMap == Integer.MAX_VALUE) {
                firstMap = call.seq();
            }
        }
        return firstMap != Integer.MAX_VALUE && lastPeek < firstMap;
    }

    private static Calculation integer(String expression, int value, int expected) {
        return new Calculation(
                expression, "Integer", String.valueOf(value), String.valueOf(expected), value == expected);
    }

    private static Calculation text(String expression, String value, String expected) {
        return new Calculation(expression, "String", value, expected, expected.equals(value));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        return new Calculation(
                expression, "Boolean", String.valueOf(value), String.valueOf(expected), value == expected);
    }

    private static Map<String, Object> asMap(Pipeline pipeline) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("stages", pipeline.stages());
        map.put(
                "elements",
                pipeline.elements().stream().map(StreamServiceImpl::asMap).toList());
        map.put("calls", pipeline.calls().stream().map(StreamServiceImpl::asMap).toList());
        map.put("result", pipeline.result());
        map.put("totalCalls", pipeline.totalCalls());
        map.put("untouchedElements", pipeline.untouchedElements());
        return map;
    }

    private static Map<String, Object> asMap(Element element) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("index", element.index());
        map.put("value", element.value());
        return map;
    }

    private static Map<String, Object> asMap(Call call) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("seq", call.seq());
        map.put("stageIndex", call.stageIndex());
        map.put("elementIndex", call.elementIndex());
        map.put("value", call.value());
        map.put("outcome", call.outcome());
        return map;
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    /** {@code "lazy-no-terminal"} → {@code "lazyNoTerminal"}, the method of {@link StreamExamples} that ran. */
    private static String methodName(String slug) {
        StringBuilder name = new StringBuilder();
        boolean upper = false;
        for (char c : slug.toCharArray()) {
            if (c == '-') {
                upper = true;
            } else {
                name.append(upper ? Character.toUpperCase(c) : c);
                upper = false;
            }
        }
        return name.toString();
    }
}
