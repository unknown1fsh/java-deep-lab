package com.javadeeplab.security.permissionmatrix.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Calculation;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Matrix;
import com.javadeeplab.security.permissionmatrix.dto.PermissionMatrixLabResult.Row;
import com.javadeeplab.security.permissionmatrix.model.PermissionMatrixExperiment;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixLabServiceImpl.ExperimentRunner;
import com.javadeeplab.security.permissionmatrix.service.impl.PermissionMatrixLabServiceImpl.Observation;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class PermissionMatrixLabServiceImplTest {
    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final ExperimentRunner runner = mock(ExperimentRunner.class);
    private final PermissionMatrixLabServiceImpl service = new PermissionMatrixLabServiceImpl(recorder, runner);

    @Test
    void returnsObservedMatrixAndRecordsMatrixAndCheckedNotes() {
        var experiment = PermissionMatrixExperiment.ROLE_PERMISSIONS;
        var matrix = new Matrix(
                "role × permission",
                "Role",
                List.of("PRODUCT_READ", "PRODUCT_DELETE"),
                List.of(new Row("ADMIN", List.of(true, true)), new Row("GUEST", List.of(true, false))));
        var row = new Calculation("roles in the role table", "Integer", "8", "8", true);
        when(runner.run(experiment)).thenReturn(new Observation(matrix, List.of(row), 0));

        var result = service.run(experiment);

        assertThat(result.experiment()).isEqualTo("role-permissions");
        assertThat(result.matrix()).isEqualTo(matrix);
        assertThat(result.calculations())
                .containsExactly(row, new Calculation("rows changed by this request", "Integer", "0", "0", true));
        var notes = notes();
        assertThat(notes).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(note.className()).isEqualTo(PermissionMatrixLabServiceImpl.class.getName());
        });
        assertThat(notes.getFirst().data()).containsOnlyKeys("matrix");
        assertThat(notes.getFirst().data().get("matrix")).isEqualTo(expectedMatrixMap(matrix));
        assertThat(notes.getLast().data()).containsOnlyKeys("calculations");
        assertThat(notes.getLast().status()).isEqualTo(TraceStatus.SUCCESS);
    }

    @Test
    void changedRowsAreReportedAsAMismatch() {
        var experiment = PermissionMatrixExperiment.ENDPOINT_ACCESS;
        var matrix = new Matrix(
                "role × endpoint", "Role", List.of("GET /api/v1/products"), List.of(new Row("ADMIN", List.of(true))));
        when(runner.run(experiment)).thenReturn(new Observation(matrix, List.of(), 1));

        var result = service.run(experiment);

        assertThat(result.experiment()).isEqualTo("endpoint-access");
        assertThat(result.calculations())
                .containsExactly(new Calculation("rows changed by this request", "Integer", "1", "0", false));
        assertThat(notes().getLast().status()).isEqualTo(TraceStatus.INFO);
    }

    @Test
    void unknownExperimentIsNotFound() {
        assertThatThrownBy(() -> PermissionMatrixExperiment.fromSlug("unknown"))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private List<TraceEvent> notes() {
        var captor = ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(2)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }

    private static Map<String, Object> expectedMatrixMap(Matrix matrix) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("title", matrix.title());
        map.put("rowHeader", matrix.rowHeader());
        map.put("columns", matrix.columns());
        map.put(
                "rows",
                matrix.rows().stream()
                        .map(row -> {
                            Map<String, Object> rowMap = new LinkedHashMap<>();
                            rowMap.put("label", row.label());
                            rowMap.put("cells", row.cells());
                            return rowMap;
                        })
                        .toList());
        return map;
    }
}
