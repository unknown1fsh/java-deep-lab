package com.javadeeplab.security.permissionmatrix.service.impl;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.sql.DataSource;

import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Calculation;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Matrix;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Row;
import com.javadeeplab.security.permissionmatrix.model.PermissionMatrixExperiment;
import com.javadeeplab.security.permissionmatrix.service.PermissionMatrixLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

/**
 * Reads the application's real roles, permissions and {@code @PreAuthorize} rules as a matrix without writing a row
 * and records two {@code OBSERVED} notes: one with the observed matrix in {@code data.matrix}, and a final one with
 * the checked facts in {@code data.calculations}.
 */
@Service
public class PermissionMatrixLabServiceImpl implements PermissionMatrixLabService {
    private static final String CLASS_NAME = PermissionMatrixLabServiceImpl.class.getName();

    private final TraceRecorder recorder;
    private final ExperimentRunner runner;

    @Autowired
    public PermissionMatrixLabServiceImpl(
            DataSource dataSource, ListableBeanFactory beanFactory, TraceRecorder recorder) {
        this(recorder, new PermissionMatrixExperimentRunner(dataSource, handlerMapping(beanFactory)));
    }

    PermissionMatrixLabServiceImpl(TraceRecorder recorder, ExperimentRunner runner) {
        this.recorder = recorder;
        this.runner = runner;
    }

    @Override
    public PermissionMatrixLabResult run(PermissionMatrixExperiment experiment) {
        Observation observation = runner.run(experiment);
        String slug = experiment.slug();
        Matrix matrix = observation.matrix();
        note(
                TraceText.get("sec02.matrix.title." + slug),
                TraceText.get("sec02.explain." + slug),
                TraceStatus.SUCCESS,
                Map.of("matrix", asMap(matrix)));

        var calculations = new ArrayList<>(observation.calculations());
        int changed = observation.rowsChanged();
        calculations.add(new Calculation(
                "rows changed by this request", "Integer", Integer.toString(changed), "0", changed == 0));
        long mismatches = calculations.stream().filter(row -> !row.exact()).count();
        note(
                TraceText.get("sec02.checked.title", calculations.size(), mismatches),
                TraceText.get("sec02.checked.explanation"),
                mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO,
                Map.of(
                        "calculations",
                        calculations.stream()
                                .map(PermissionMatrixLabServiceImpl::asMap)
                                .toList()));
        return new PermissionMatrixLabResult(slug, matrix, List.copyOf(calculations));
    }

    private void note(String title, String explanation, TraceStatus status, Map<String, Object> data) {
        recorder.record(TraceRecorder.event(EventType.NOTE, Layer.SERVICE, title)
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName("run")
                .explanation(explanation)
                .status(status)
                .data(data));
    }

    private static RequestMappingHandlerMapping handlerMapping(ListableBeanFactory beanFactory) {
        if (beanFactory.containsBean("requestMappingHandlerMapping")) {
            return beanFactory.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping.class);
        }
        return beanFactory.getBean(RequestMappingHandlerMapping.class);
    }

    private static Map<String, Object> asMap(Matrix matrix) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", matrix.title());
        map.put("rowHeader", matrix.rowHeader());
        map.put("columns", matrix.columns());
        map.put(
                "rows",
                matrix.rows().stream()
                        .map(PermissionMatrixLabServiceImpl::asMap)
                        .toList());
        return map;
    }

    private static Map<String, Object> asMap(Row row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("label", row.label());
        map.put("cells", row.cells());
        return map;
    }

    private static Map<String, Object> asMap(Calculation row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", row.expression());
        map.put("type", row.type());
        map.put("value", row.value());
        map.put("expected", row.expected());
        map.put("exact", row.exact());
        return map;
    }

    interface ExperimentRunner {
        Observation run(PermissionMatrixExperiment experiment);
    }

    record Observation(Matrix matrix, List<Calculation> calculations, int rowsChanged) {}
}
