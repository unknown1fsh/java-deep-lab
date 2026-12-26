package com.javadeeplab.security.playground.service.impl;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Calculation;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Matrix;
import com.javadeeplab.security.playground.dto.SecurityPlaygroundLabResult.Row;
import com.javadeeplab.security.playground.model.SecurityPlaygroundExperiment;
import com.javadeeplab.security.playground.service.SecurityPlaygroundLabService;
import com.javadeeplab.security.playground.service.impl.SecurityPlaygroundExperimentRunner.Scenario;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class SecurityPlaygroundLabServiceImpl implements SecurityPlaygroundLabService {
    private final TraceRecorder recorder;
    private final SecurityPlaygroundExperimentRunner runner = new SecurityPlaygroundExperimentRunner();

    public SecurityPlaygroundLabServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public SecurityPlaygroundLabResult run(SecurityPlaygroundExperiment experiment) {
        String slug = experiment.slug();
        List<Scenario> scenarios = runner.run(experiment);
        String title = TraceText.get("sec04.matrix.title." + slug);
        Matrix matrix = new Matrix(
                title,
                TraceText.get("sec04.matrix.row-header"),
                List.of("expected", "observed", "match"),
                scenarios.stream().map(Scenario::matrixRow).toList());
        note(title, TraceText.get("sec04.explain." + slug), TraceStatus.SUCCESS, Map.of("matrix", asMap(matrix)));

        List<Calculation> calculations =
                scenarios.stream().map(Scenario::calculation).toList();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec04.checked.title", calculations.size(), mismatches),
                TraceText.get("sec04.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(SecurityPlaygroundLabServiceImpl::asMap)
                                .toList()));
        return new SecurityPlaygroundLabResult(slug, matrix, calculations);
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(SecurityPlaygroundLabServiceImpl.class.getName())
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
                                .map(SecurityPlaygroundLabServiceImpl::asMap)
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
