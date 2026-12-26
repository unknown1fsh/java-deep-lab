package com.javadeeplab.security.oidc.service.impl;

import java.net.URI;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.stereotype.Service;

import com.javadeeplab.security.oidc.dto.OidcLabResult;
import com.javadeeplab.security.oidc.dto.OidcLabResult.Calculation;
import com.javadeeplab.security.oidc.dto.OidcLabResult.Matrix;
import com.javadeeplab.security.oidc.dto.OidcLabResult.Row;
import com.javadeeplab.security.oidc.model.OidcExperiment;
import com.javadeeplab.security.oidc.service.OidcLabService;
import com.javadeeplab.shared.exception.BusinessException;
import com.javadeeplab.shared.exception.ErrorCode;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
@ConditionalOnBooleanProperty("lab.keycloak.enabled")
public class OidcLabServiceImpl implements OidcLabService {
    private final TraceRecorder recorder;
    private final OidcExperimentRunner runner;

    public OidcLabServiceImpl(
            TraceRecorder recorder,
            @Value("${lab.keycloak.issuer-uri:http://localhost:8180/realms/java-deep-lab}") URI issuer,
            @Value("${lab.keycloak.service-client-id:jdl-lab-service}") String clientId,
            @Value("${lab.keycloak.client-secret:}") String clientSecret) {
        this.recorder = recorder;
        this.runner = new OidcExperimentRunner(new KeycloakLabClient(issuer, clientId, clientSecret));
    }

    @Override
    public OidcLabResult run(OidcExperiment experiment) {
        String slug = experiment.slug();
        OidcExperimentRunner.Run run;
        try {
            run = runner.run(experiment);
        } catch (KeycloakLabClient.Unavailable failure) {
            String explanation = TraceText.get("sec07.unavailable.explanation");
            note(TraceText.get("sec07.unavailable.title"), explanation, TraceStatus.FAILED, Map.of());
            throw new BusinessException(ErrorCode.KEYCLOAK_LAB_UNAVAILABLE, explanation);
        }
        String title = TraceText.get("sec07.matrix.title." + slug);
        Matrix matrix = new Matrix(title, run.rowHeader(), run.columns(), run.rows());
        note(title, TraceText.get("sec07.explain." + slug), TraceStatus.SUCCESS, Map.of("matrix", asMap(matrix)));

        List<Calculation> calculations = run.calculations();
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec07.checked.title", calculations.size(), mismatches),
                TraceText.get("sec07.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream().map(OidcLabServiceImpl::asMap).toList()));
        return new OidcLabResult(slug, matrix, calculations);
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(OidcLabServiceImpl.class.getName())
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
                "rows", matrix.rows().stream().map(OidcLabServiceImpl::asMap).toList());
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
