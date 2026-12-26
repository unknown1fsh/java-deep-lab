package com.javadeeplab.security.jwks.service.impl;

import java.util.Map;

import org.springframework.stereotype.Service;

import com.javadeeplab.security.jwks.dto.JwksLabResult;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Calculation;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Matrix;
import com.javadeeplab.security.jwks.dto.JwksLabResult.Row;
import com.javadeeplab.security.jwks.model.JwksExperiment;
import com.javadeeplab.security.jwks.service.JwksLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class JwksLabServiceImpl implements JwksLabService {
    private final TraceRecorder recorder;
    private final JwksExperimentRunner runner = new JwksExperimentRunner();

    public JwksLabServiceImpl(TraceRecorder recorder) {
        this.recorder = recorder;
    }

    @Override
    public JwksLabResult run(JwksExperiment experiment) {
        String slug = experiment.slug();
        JwksLabResult result = runner.run(experiment);
        Matrix matrix = result.matrix();
        note(
                matrix.title(),
                TraceText.get("sec08.explain." + slug),
                TraceStatus.SUCCESS,
                Map.of("matrix", asMap(matrix)));

        var calculations = result.calculations();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec08.checked.title", calculations.size(), mismatches),
                TraceText.get("sec08.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream().map(JwksLabServiceImpl::asMap).toList()));
        return result;
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(JwksLabServiceImpl.class.getName())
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
                "rows", matrix.rows().stream().map(JwksLabServiceImpl::asMap).toList());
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
