package com.javadeeplab.security.useradmin.service.impl;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.sql.DataSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Audit;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Calculation;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Matrix;
import com.javadeeplab.security.useradmin.model.UserAdminExperiment;
import com.javadeeplab.security.useradmin.service.UserAdminLabService;
import com.javadeeplab.security.useradmin.service.impl.UserAdminExperimentRunner.Observation;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

@Service
public class UserAdminLabServiceImpl implements UserAdminLabService {
    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public UserAdminLabServiceImpl(DataSource dataSource, TraceRecorder recorder) {
        this(recorder, new UserAdminExperimentRunner(dataSource));
    }

    UserAdminLabServiceImpl(TraceRecorder recorder, ExperimentRunner runner) {
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public UserAdminLabResult run(UserAdminExperiment experiment) {
        var observation = runner.run(experiment, UUID.randomUUID());
        var facts = observation.facts();
        note(facts.before().title(), TraceText.get("sec03.before"), TraceStatus.SUCCESS, matrixData(facts.before()));
        if (experiment == UserAdminExperiment.LAST_ADMIN_GUARD) {
            note(
                    TraceText.get("sec03.lock.title"),
                    TraceText.get("sec03.lock.explain"),
                    TraceStatus.SUCCESS,
                    Map.of("contenderBlocked", true));
        }
        for (Audit decision : facts.decisions()) {
            note(
                    TraceText.get(
                            "sec03.decision", decision.actor(), decision.action(), decision.target(), decision.role()),
                    decision.decision() + " / " + decision.reason(),
                    TraceStatus.INFO,
                    Map.of(
                            "actor",
                            decision.actor(),
                            "action",
                            decision.action(),
                            "target",
                            decision.target(),
                            "role",
                            decision.role(),
                            "decision",
                            decision.decision(),
                            "reason",
                            decision.reason()));
        }
        note(facts.after().title(), TraceText.get("sec03.after"), TraceStatus.SUCCESS, matrixData(facts.after()));

        var calculations = calculations(experiment, observation);
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec03.checked", calculations.size(), mismatches),
                TraceText.get(
                        experiment == UserAdminExperiment.LAST_ADMIN_GUARD
                                ? "sec03.cleanup.delete"
                                : "sec03.cleanup.rollback"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(UserAdminLabServiceImpl::calculationData)
                                .toList()));
        return new UserAdminLabResult(
                experiment.slug(), facts.before(), facts.after(), facts.decisions(), calculations);
    }

    private static List<Calculation> calculations(UserAdminExperiment experiment, Observation observation) {
        var facts = observation.facts();
        int expectedAllowed = experiment == UserAdminExperiment.SELF_LOCKOUT ? 0 : 1;
        int expectedDenied = switch (experiment) {
            case ASSIGN_ROLE -> 0;
            case LAST_ADMIN_GUARD, SELF_LOCKOUT -> 1;
            case PRIVILEGE_ESCALATION -> 2;
        };
        var calculations = new ArrayList<Calculation>();
        calculations.add(fact("audit rows", facts.decisions().size(), expectedAllowed + expectedDenied));
        calculations.add(fact("ALLOWED audit rows", countDecisions(facts.decisions(), "ALLOWED"), expectedAllowed));
        calculations.add(fact("DENIED audit rows", countDecisions(facts.decisions(), "DENIED"), expectedDenied));
        Matrix after = facts.after();
        switch (experiment) {
            case ASSIGN_ROLE -> calculations.add(fact("dave has MANAGER", hasRole(after, "dave", "MANAGER"), true));
            case PRIVILEGE_ESCALATION -> {
                calculations.add(fact("bob has ADMIN", hasRole(after, "bob", "ADMIN"), false));
                calculations.add(fact("carol has ADMIN", hasRole(after, "carol", "ADMIN"), false));
                calculations.add(fact("dave has VIEWER", hasRole(after, "dave", "VIEWER"), true));
            }
            case LAST_ADMIN_GUARD -> {
                int adminColumn = after.columns().indexOf("ADMIN");
                int count = (int) after.rows().stream()
                        .filter(row -> row.cells().get(adminColumn))
                        .count();
                int lastAdminDenials = (int) facts.decisions().stream()
                        .filter(row -> row.reason().equals("LAST_ADMIN"))
                        .count();
                calculations.add(fact("LAST_ADMIN denials", lastAdminDenials, 1));
                calculations.add(fact("remaining ADMIN users", count, 1));
            }
            case SELF_LOCKOUT -> calculations.add(fact("alice has ADMIN", hasRole(after, "alice", "ADMIN"), true));
        }
        calculations.add(fact("rows left by this request", observation.rowsLeft(), 0));
        return List.copyOf(calculations);
    }

    private static int countDecisions(List<Audit> audits, String decision) {
        return (int)
                audits.stream().filter(row -> row.decision().equals(decision)).count();
    }

    private static boolean hasRole(Matrix matrix, String username, String role) {
        int column = matrix.columns().indexOf(role);
        return matrix.rows().stream()
                .filter(row -> row.label().equals(username))
                .findFirst()
                .orElseThrow()
                .cells()
                .get(column);
    }

    private static Calculation fact(String expression, Object value, Object expected) {
        return new Calculation(
                expression,
                expected.getClass().getSimpleName(),
                value.toString(),
                expected.toString(),
                value.equals(expected));
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(UserAdminLabServiceImpl.class.getName())
                .methodName("run")
                .explanation(explanation)
                .status(status)
                .data(data));
    }

    private static Map<String, Object> matrixData(Matrix matrix) {
        return Map.of(
                "matrix",
                Map.of(
                        "title",
                        matrix.title(),
                        "rowHeader",
                        matrix.rowHeader(),
                        "columns",
                        matrix.columns(),
                        "rows",
                        matrix.rows().stream()
                                .map(row -> Map.of("label", row.label(), "cells", row.cells()))
                                .toList()));
    }

    private static Map<String, Object> calculationData(Calculation row) {
        return Map.of(
                "expression",
                row.expression(),
                "type",
                row.type(),
                "value",
                row.value(),
                "expected",
                row.expected(),
                "exact",
                row.exact());
    }

    interface ExperimentRunner {
        Observation run(UserAdminExperiment experiment, UUID runId);
    }
}
