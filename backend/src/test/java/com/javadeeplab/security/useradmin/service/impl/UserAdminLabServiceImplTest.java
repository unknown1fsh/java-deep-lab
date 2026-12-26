package com.javadeeplab.security.useradmin.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Audit;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Calculation;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Matrix;
import com.javadeeplab.security.useradmin.dto.UserAdminLabResult.Row;
import com.javadeeplab.security.useradmin.model.UserAdminExperiment;
import com.javadeeplab.security.useradmin.service.impl.UserAdminExperimentRunner.Facts;
import com.javadeeplab.security.useradmin.service.impl.UserAdminExperimentRunner.Observation;
import com.javadeeplab.security.useradmin.service.impl.UserAdminLabServiceImpl.ExperimentRunner;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class UserAdminLabServiceImplTest {
    @Test
    void reportsObservedDecisionsAndARealCleanupMismatch() {
        var recorder = mock(TraceRecorder.class);
        var runner = mock(ExperimentRunner.class);
        var before = new Matrix("Before", "User", List.of("MANAGER"), List.of(new Row("dave", List.of(false))));
        var after = new Matrix("After", "User", List.of("MANAGER"), List.of(new Row("dave", List.of(true))));
        var audit = new Audit("alice", "GRANT", "dave", "MANAGER", "ALLOWED", "ALLOWED");
        var experiment = UserAdminExperiment.ASSIGN_ROLE;
        when(runner.run(eq(experiment), any()))
                .thenReturn(new Observation(new Facts(before, after, List.of(audit)), 1));

        var result = new UserAdminLabServiceImpl(recorder, runner).run(experiment);

        assertThat(result.experiment()).isEqualTo(experiment.slug());
        assertThat(result.before()).isEqualTo(before);
        assertThat(result.after()).isEqualTo(after);
        assertThat(result.decisions()).containsExactly(audit);
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("audit rows", "Integer", "1", "1", true),
                        new Calculation("ALLOWED audit rows", "Integer", "1", "1", true),
                        new Calculation("DENIED audit rows", "Integer", "0", "0", true),
                        new Calculation("dave has MANAGER", "Boolean", "true", "true", true),
                        new Calculation("rows left by this request", "Integer", "1", "0", false));

        var captor = ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(4)).record(captor.capture());
        var notes = captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
        assertThat(notes).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        });
        assertThat(notes.get(0).data()).containsOnlyKeys("matrix");
        assertThat(notes.get(1).data()).containsEntry("decision", "ALLOWED").containsEntry("actor", "alice");
        assertThat(notes.get(2).data()).containsOnlyKeys("matrix");
        assertThat(notes.get(3).data()).containsOnlyKeys("calculations");
        assertThat(notes.get(3).status()).isEqualTo(TraceStatus.INFO);
    }
}
