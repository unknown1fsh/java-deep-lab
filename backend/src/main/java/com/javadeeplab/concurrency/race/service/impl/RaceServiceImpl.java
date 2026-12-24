package com.javadeeplab.concurrency.race.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.concurrency.race.dto.RaceResult;
import com.javadeeplab.concurrency.race.dto.RaceResult.Calculation;
import com.javadeeplab.concurrency.race.dto.RaceResult.Lane;
import com.javadeeplab.concurrency.race.dto.RaceResult.Step;
import com.javadeeplab.concurrency.race.dto.RaceResult.Threads;
import com.javadeeplab.concurrency.race.model.RaceExperiment;
import com.javadeeplab.concurrency.race.service.RaceService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Runs one experiment with real platform threads through {@link RaceWorker} and records two {@code OBSERVED} notes:
 * one with the observed thread timeline in {@code data.threads}, and a final one with the expected counter, the
 * actual counter and the lost updates in {@code data.calculations}.
 */
@Service
public class RaceServiceImpl implements RaceService {

    private static final String CLASS_NAME = RaceWorker.class.getName();

    private final TraceRecorder recorder;

    public RaceServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public RaceResult run(RaceExperiment experiment) {
        String slug = experiment.slug();
        String methodName = methodName(experiment);
        Threads threads = threads(experiment);

        Map<String, Object> threadData = new LinkedHashMap<>();
        threadData.put("threads", asMap(threads));
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get(
                                "cc01." + slug + ".title", threads.expected(), threads.actual(), threads.lostUpdates()))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("cc01." + slug + ".explanation"))
                .status(TraceStatus.SUCCESS)
                .data(threadData));

        List<Calculation> calculations = calculations(threads);
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("cc01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("cc01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream().map(RaceServiceImpl::asMap).toList())));
        return new RaceResult(slug, threads, calculations);
    }

    private static Threads threads(RaceExperiment experiment) {
        return switch (experiment) {
            case LOST_UPDATE -> RaceWorker.lostUpdate();
            case SYNCHRONIZED_FIX -> RaceWorker.synchronizedFix();
            case ATOMIC_FIX -> RaceWorker.atomicFix();
            case UNSYNCHRONIZED_LOOP -> RaceWorker.unsynchronizedLoop();
        };
    }

    /** The facts the lesson teaches, checked against the counter the real threads left behind. */
    private static List<Calculation> calculations(Threads threads) {
        return List.of(
                integer("expected counter", threads.expected(), threads.expected()),
                integer("actual counter", threads.actual(), threads.expected()),
                integer("lost updates", String.valueOf(threads.lostUpdates()), "0"));
    }

    private static String methodName(RaceExperiment experiment) {
        return switch (experiment) {
            case LOST_UPDATE -> "lostUpdate";
            case SYNCHRONIZED_FIX -> "synchronizedFix";
            case ATOMIC_FIX -> "atomicFix";
            case UNSYNCHRONIZED_LOOP -> "unsynchronizedLoop";
        };
    }

    private static Calculation integer(String expression, String value, String expected) {
        return new Calculation(expression, "Integer", value, expected, expected.equals(value));
    }

    private static Map<String, Object> asMap(Threads threads) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("lanes", threads.lanes().stream().map(RaceServiceImpl::asMap).toList());
        map.put("steps", threads.steps().stream().map(RaceServiceImpl::asMap).toList());
        map.put("expected", threads.expected());
        map.put("actual", threads.actual());
        map.put("lostUpdates", threads.lostUpdates());
        return map;
    }

    private static Map<String, Object> asMap(Lane lane) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("name", lane.name());
        return map;
    }

    private static Map<String, Object> asMap(Step step) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("seq", step.seq());
        map.put("lane", step.lane());
        map.put("action", step.action());
        map.put("value", step.value());
        if (step.note() != null) {
            map.put("note", step.note());
        }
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
}
