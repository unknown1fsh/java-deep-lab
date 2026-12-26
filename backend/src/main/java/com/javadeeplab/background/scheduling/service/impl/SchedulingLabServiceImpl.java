package com.javadeeplab.background.scheduling.service.impl;

import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.background.scheduling.dto.SchedulingLabResult;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Calculation;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Matrix;
import com.javadeeplab.background.scheduling.dto.SchedulingLabResult.Row;
import com.javadeeplab.background.scheduling.model.SchedulingExperiment;
import com.javadeeplab.background.scheduling.service.SchedulingLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class SchedulingLabServiceImpl implements SchedulingLabService {
    private final TraceRecorder recorder;
    private final SchedulingExperimentRunner runner;

    public SchedulingLabServiceImpl(TraceRecorder recorder, SchedulingExperimentRunner runner) {
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public SchedulingLabResult run(SchedulingExperiment experiment) {
        String slug = experiment.slug();
        SchedulingLabResult result = runner.run(experiment);
        Matrix matrix = result.matrix();
        note(
                matrix.title(),
                TraceText.get("sch01.explain." + slug),
                TraceStatus.SUCCESS,
                Map.of("matrix", asMap(matrix)));

        var calculations = result.calculations();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sch01.checked.title", calculations.size(), mismatches),
                TraceText.get("sch01.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(SchedulingLabServiceImpl::asMap)
                                .toList()));
        return result;
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(SchedulingLabServiceImpl.class.getName())
                .methodName("run")
                .explanation(explanation)
                .status(status)
                .data(data));
    }

    private static Map<String, Object> asMap(Matrix matrix) {
        return Map.of(
                "title", matrix.title(),
                "rowHeader", matrix.rowHeader(),
                "columns", matrix.columns(),
                "rows",
                        matrix.rows().stream()
                                .map(SchedulingLabServiceImpl::asMap)
                                .toList());
    }

    private static Map<String, Object> asMap(Row row) {
        return Map.of("label", row.label(), "cells", row.cells());
    }

    private static Map<String, Object> asMap(Calculation row) {
        return Map.of(
                "expression", row.expression(),
                "type", row.type(),
                "value", row.value(),
                "expected", row.expected(),
                "exact", row.exact());
    }
}
