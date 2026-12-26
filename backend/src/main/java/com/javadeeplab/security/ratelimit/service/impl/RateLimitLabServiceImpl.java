package com.javadeeplab.security.ratelimit.service.impl;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult;
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Calculation;
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Matrix;
import com.javadeeplab.security.ratelimit.dto.RateLimitLabResult.Row;
import com.javadeeplab.security.ratelimit.model.RateLimitExperiment;
import com.javadeeplab.security.ratelimit.service.RateLimitLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class RateLimitLabServiceImpl implements RateLimitLabService {
    private final TraceRecorder recorder;
    private final RateLimitExperimentRunner runner = new RateLimitExperimentRunner();

    public RateLimitLabServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public RateLimitLabResult run(RateLimitExperiment experiment) {
        String slug = experiment.slug();
        var run = runner.run(experiment);
        String title = TraceText.get("sec05.matrix.title." + slug);
        Matrix matrix = new Matrix(
                title,
                TraceText.get("sec05.matrix.row-header"),
                List.of(
                        TraceText.get("sec05.matrix.expected"),
                        TraceText.get("sec05.matrix.observed"),
                        TraceText.get("sec05.matrix.match")),
                run.matrixRows());
        note(title, TraceText.get("sec05.explain." + slug), TraceStatus.SUCCESS, Map.of("matrix", asMap(matrix)));

        List<Calculation> calculations = run.calculations();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec05.checked.title", calculations.size(), mismatches),
                TraceText.get("sec05.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(RateLimitLabServiceImpl::asMap)
                                .toList()));
        return new RateLimitLabResult(slug, matrix, calculations);
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(RateLimitLabServiceImpl.class.getName())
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
                                .map(RateLimitLabServiceImpl::asMap)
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
