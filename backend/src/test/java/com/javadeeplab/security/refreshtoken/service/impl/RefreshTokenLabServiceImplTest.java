package com.javadeeplab.security.refreshtoken.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.security.refreshtoken.dto.RefreshTokenLabResult.Calculation;
import com.javadeeplab.security.refreshtoken.model.RefreshTokenExperiment;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenExperimentRunner.Facts;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenExperimentRunner.Observation;
import com.javadeeplab.security.refreshtoken.service.impl.RefreshTokenLabServiceImpl.ExperimentRunner;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class RefreshTokenLabServiceImplTest {
    private final TraceRecorder recorder = mock(TraceRecorder.class);
    private final ExperimentRunner runner = mock(ExperimentRunner.class);
    private final RefreshTokenLabServiceImpl service = new RefreshTokenLabServiceImpl(recorder, runner);

    @Test
    void returnsObservedRowsAndTokensAndRecordsCheckedNote() {
        var experiment = RefreshTokenExperiment.ROTATION;
        var row = new Calculation("family rows", "Integer", "3", "3", true);
        var tokens = Map.of("T1", "abcdef…");
        when(runner.run(eq(experiment), any()))
                .thenReturn(new Observation(new Facts(tokens, List.of(row)), 0, List.of("SELECT 1")));

        var result = service.run(experiment);

        assertThat(result.experiment()).isEqualTo("rotation");
        assertThat(result.tokens()).isEqualTo(tokens);
        assertThat(result.calculations())
                .containsExactly(row, new Calculation("rows left by this request", "Integer", "0", "0", true));
        var notes = notes();
        assertThat(notes).allSatisfy(note -> {
            assertThat(note.eventType()).isEqualTo(EventType.NOTE);
            assertThat(note.observationType()).isEqualTo(ObservationType.OBSERVED);
        });
        assertThat(notes.getFirst().data()).containsEntry("sql", "SELECT 1").containsEntry("tokens", tokens);
        assertThat(notes.getLast().data()).containsOnlyKeys("calculations");
        assertThat(notes.getLast().status()).isEqualTo(TraceStatus.SUCCESS);
    }

    @Test
    void leftoverRowsAreReportedAsAMismatch() {
        var experiment = RefreshTokenExperiment.EXPIRED;
        when(runner.run(eq(experiment), any()))
                .thenReturn(new Observation(new Facts(Map.of(), List.of()), 1, List.of()));

        assertThat(service.run(experiment).calculations())
                .containsExactly(new Calculation("rows left by this request", "Integer", "1", "0", false));
        assertThat(notes().getLast().status()).isEqualTo(TraceStatus.INFO);
    }

    private List<TraceEvent> notes() {
        var captor = ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(3)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }
}
