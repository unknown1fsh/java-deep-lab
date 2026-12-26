package com.javadeeplab.security.refreshtoken.service.impl;

import java.time.Clock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult;
import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult.Calculation;
import com.javadeeplab.security.refreshtoken.model.RefreshTokenExperiment;
import com.javadeeplab.security.refreshtoken.service.RefreshTokenLabService;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenExperimentRunner.Observation;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class RefreshTokenLabServiceImpl implements RefreshTokenLabService {
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public RefreshTokenLabServiceImpl(
            DataSource dataSource, TraceRecorder recorder, RefreshTokenSqlCapture sqlCapture) {
        this(recorder, new RefreshTokenExperimentRunner(dataSource, sqlCapture, Clock.systemUTC()));
    }

    RefreshTokenLabServiceImpl(TraceRecorder recorder, ExperimentRunner runner) {
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public RefreshTokenLabResult run(RefreshTokenExperiment experiment) {
        var observation = runner.run(experiment, UUID.randomUUID());
        String slug = experiment.slug();
        String explanation = TraceText.get("sec01.explain." + slug);
        note(
                TraceText.get("sec01.step." + slug),
                explanation,
                TraceStatus.SUCCESS,
                Map.of(
                        "refreshTokenStep",
                        slug,
                        "tokens",
                        observation.facts().tokens(),
                        "sql",
                        String.join("\n", observation.sql())));

        int left = observation.rowsLeft();
        note(
                TraceText.get("sec01.cleanup.title", left),
                TraceText.get(
                        experiment == RefreshTokenExperiment.CONCURRENT_ROTATION
                                ? "sec01.cleanup.delete"
                                : "sec01.cleanup.rollback"),
                left == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of("refreshTokenStep", "cleanup", "rowsLeft", left));

        var calculations = new ArrayList<>(observation.facts().calculations());
        calculations.add(
                new Calculation("rows left by this request", "Integer", Integer.toString(left), "0", left == 0));
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec01.checked.title", calculations.size(), mismatches),
                explanation,
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(RefreshTokenLabServiceImpl::asMap)
                                .toList()));
        return new RefreshTokenLabResult(
                slug, List.copyOf(calculations), observation.facts().tokens());
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(RefreshTokenLabServiceImpl.class.getName())
                .methodName("run")
                .explanation(explanation)
                .status(status)
                .data(data));
    }

    private static Map<String, Object> asMap(Calculation row) {
        return Map.of(
                "expression", row.expression(),
                "type", row.type(),
                "value", row.value(),
                "expected", row.expected(),
                "exact", row.exact());
    }

    interface ExperimentRunner {
        Observation run(RefreshTokenExperiment experiment, UUID family);
    }
}
