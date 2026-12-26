package com.javadeeplab.security.unsafe.service.impl;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Service;

import com.javadeeplab.security.unsafe.dto.UnsafeLabResult;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Calculation;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Matrix;
import com.javadeeplab.security.unsafe.dto.UnsafeLabResult.Row;
import com.javadeeplab.security.unsafe.model.UnsafeExperiment;
import com.javadeeplab.security.unsafe.service.UnsafeLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
@ConditionalOnBooleanProperty("lab.unsafe-lab.enabled")
public class UnsafeLabServiceImpl implements UnsafeLabService {
    private final TraceRecorder recorder;
    private final UnsafeExperimentRunner runner;

    public UnsafeLabServiceImpl(TraceRecorder recorder, DataSource dataSource) {
        this.recorder = recorder;
        this.runner = new UnsafeExperimentRunner(new UnsafeLabStore(dataSource));
    }

    @Override
    public UnsafeLabResult run(UnsafeExperiment experiment) {
        String slug = experiment.slug();
        UnsafeExperimentRunner.Run run;
        try {
            run = runner.run(experiment);
        } catch (SQLException failure) {
            throw new IllegalStateException("Unsafe lab experiment failed: " + slug, failure);
        }
        String title = TraceText.get("sec06.matrix.title." + slug);
        Matrix matrix = new Matrix(
                title,
                TraceText.get("sec06.matrix.row-header"),
                List.of(
                        TraceText.get("sec06.matrix.expected"),
                        TraceText.get("sec06.matrix.observed"),
                        TraceText.get("sec06.matrix.match")),
                run.rows());
        note(title, TraceText.get("sec06.explain." + slug), TraceStatus.SUCCESS, Map.of("matrix", asMap(matrix)));

        List<Calculation> calculations = run.calculations();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec06.checked.title", calculations.size(), mismatches),
                TraceText.get("sec06.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream().map(UnsafeLabServiceImpl::asMap).toList()));
        return new UnsafeLabResult(slug, matrix, calculations);
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(UnsafeLabServiceImpl.class.getName())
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
                "rows", matrix.rows().stream().map(UnsafeLabServiceImpl::asMap).toList());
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
