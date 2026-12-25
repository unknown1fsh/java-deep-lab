package com.javadeeplab.database.rollback.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult;
import com.javadeeplab.database.rollback.dto.TransactionRollbackLabResult.Calculation;
import com.javadeeplab.database.rollback.model.TransactionRollbackExperiment;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackLabServiceImpl.Observation;
import com.javadeeplab.database.rollback.service.impl.TransactionRollbackLabServiceImpl.RollbackRunner;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class TransactionRollbackLabServiceImplTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> TransactionRollbackExperiment.fromSlug("rollback-everything"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Rollback experiment");
    }

    @Test
    @Timeout(5)
    void everyRollbackRuleHasASlugAndAMethodName() {
        assertThat(TransactionRollbackExperiment.values())
                .extracting(TransactionRollbackExperiment::slug)
                .containsExactly(
                        "runtime-exception",
                        "checked-exception",
                        "rollback-for",
                        "no-rollback-for",
                        "caught-inside",
                        "unexpected-rollback",
                        "error",
                        "set-rollback-only");
        assertThat(TransactionRollbackExperiment.values())
                .extracting(TransactionRollbackLabServiceImpl::methodName)
                .containsExactly(
                        "runtimeException",
                        "checkedException",
                        "rollbackFor",
                        "noRollbackFor",
                        "caughtInside",
                        "unexpectedRollback",
                        "error",
                        "setRollbackOnly");
        for (TransactionRollbackExperiment experiment : TransactionRollbackExperiment.values()) {
            assertThat(TransactionRollbackExperiment.fromSlug(experiment.slug()))
                    .isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(20)
    void runtimeExceptionRollsBackWithNoSurvivingRows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        Fixture fixture = new Fixture(new Observation(true, "IllegalStateException"), List.of());
        TransactionRollbackLabResult result =
                fixture.runnerCapturing(runId).run(TransactionRollbackExperiment.RUNTIME_EXCEPTION);

        assertThat(result.experiment()).isEqualTo("runtime-exception");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "IllegalStateException", "IllegalStateException", true),
                        new Calculation("transaction rolled back", "Boolean", "true", "true", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));

        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate)
                .queryForList(TransactionRollbackLabServiceImpl.SELECT_LABELS, String.class, runId.get());
        order.verify(jdbcTemplate).update(TransactionRollbackLabServiceImpl.DELETE_RUN, runId.get());
        order.verify(jdbcTemplate).queryForObject(TransactionRollbackLabServiceImpl.COUNT_RUN, Long.class, runId.get());

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent observed = events.get(0);
        assertNote(observed, "runtimeException", TraceStatus.SUCCESS);
        assertThat(observed.title())
                .isEqualTo("Rollback experiment runtime-exception: rolled back=true,"
                        + " exception=IllegalStateException, 0 row(s) survived");
        assertThat(observed.explanation()).isNotBlank();
        assertThat(observed.data()).containsOnlyKeys("rollback");
        assertThat(rollback(observed))
                .containsOnlyKeys("experiment", "exception", "rolledBack", "survivingRows", "survivingLabels")
                .containsEntry("experiment", "runtime-exception")
                .containsEntry("exception", "IllegalStateException")
                .containsEntry("rolledBack", true)
                .containsEntry("survivingRows", 0)
                .containsEntry("survivingLabels", List.of());

        TraceEvent checked = events.get(1);
        assertNote(checked, "runtimeException", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 5 rollback facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(5).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void checkedExceptionCommitsByDefault() {
        Fixture fixture = new Fixture(new Observation(false, "LabCheckedException"), List.of("checked-exception"));

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.CHECKED_EXCEPTION);

        assertThat(result.experiment()).isEqualTo("checked-exception");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "LabCheckedException", "LabCheckedException", true),
                        new Calculation("transaction rolled back", "Boolean", "false", "false", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "checked-exception", "checked-exception", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void rollbackForRollsBackTheCheckedException() {
        Fixture fixture = new Fixture(new Observation(true, "LabCheckedException"), List.of());

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.ROLLBACK_FOR);

        assertThat(result.experiment()).isEqualTo("rollback-for");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "LabCheckedException", "LabCheckedException", true),
                        new Calculation("transaction rolled back", "Boolean", "true", "true", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void noRollbackForCommitsTheRuntimeException() {
        Fixture fixture = new Fixture(new Observation(false, "IllegalArgumentException"), List.of("no-rollback-for"));

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.NO_ROLLBACK_FOR);

        assertThat(result.experiment()).isEqualTo("no-rollback-for");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "exception", "String", "IllegalArgumentException", "IllegalArgumentException", true),
                        new Calculation("transaction rolled back", "Boolean", "false", "false", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "no-rollback-for", "no-rollback-for", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void caughtInsideCommitsTheRow() {
        Fixture fixture = new Fixture(new Observation(false, "none"), List.of("caught-inside"));

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.CAUGHT_INSIDE);

        assertThat(result.experiment()).isEqualTo("caught-inside");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("transaction rolled back", "Boolean", "false", "false", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "caught-inside", "caught-inside", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void unexpectedRollbackThrowsAndDiscardsBothRows() {
        Fixture fixture = new Fixture(new Observation(true, "UnexpectedRollbackException"), List.of());

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.UNEXPECTED_ROLLBACK);

        assertThat(result.experiment()).isEqualTo("unexpected-rollback");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "exception",
                                "String",
                                "UnexpectedRollbackException",
                                "UnexpectedRollbackException",
                                true),
                        new Calculation("transaction rolled back", "Boolean", "true", "true", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void errorRollsBackTheTransaction() {
        Fixture fixture = new Fixture(new Observation(true, "AssertionError"), List.of());

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.ERROR);

        assertThat(result.experiment()).isEqualTo("error");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "AssertionError", "AssertionError", true),
                        new Calculation("transaction rolled back", "Boolean", "true", "true", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void setRollbackOnlyRollsBackWithoutAnException() {
        Fixture fixture = new Fixture(new Observation(true, "none"), List.of());

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.SET_ROLLBACK_ONLY);

        assertThat(result.experiment()).isEqualTo("set-rollback-only");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("transaction rolled back", "Boolean", "true", "true", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
        TraceEvent observed = fixture.recordedEvents(2).get(0);
        assertThat(rollback(observed)).containsEntry("exception", "none").containsEntry("rolledBack", true);
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Fixture fixture = new Fixture(new Observation(false, "none"), List.of());

        TransactionRollbackLabResult result = fixture.run(TransactionRollbackExperiment.RUNTIME_EXCEPTION);

        assertThat(result.calculations().get(0))
                .isEqualTo(new Calculation("exception", "String", "none", "IllegalStateException", false));
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 5 rollback facts; 2 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        RollbackRunner failing = (experiment, id) -> {
            runId.set(id);
            throw new IllegalStateException("child context failed");
        };
        TransactionRollbackLabServiceImpl service =
                new TransactionRollbackLabServiceImpl(jdbcTemplate, recorder, failing);

        assertThatThrownBy(() -> service.run(TransactionRollbackExperiment.RUNTIME_EXCEPTION))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("child context failed");

        verify(jdbcTemplate).update(TransactionRollbackLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never()).queryForList(anyString(), eq(String.class), any(Object[].class));
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(TransactionRollbackLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> rollback(TraceEvent event) {
        return (Map<String, Object>) event.data().get("rollback");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    /** Mocked JdbcTemplate and TraceRecorder plus a stub runner for one service call. */
    private final class Fixture {

        private final Observation observation;
        private final List<String> survivingLabels;
        private UUID runId;

        private Fixture(Observation observation, List<String> survivingLabels) {
            this.observation = observation;
            this.survivingLabels = survivingLabels;
            when(jdbcTemplate.queryForList(
                            eq(TransactionRollbackLabServiceImpl.SELECT_LABELS), eq(String.class), any(Object[].class)))
                    .thenReturn(survivingLabels);
            when(jdbcTemplate.queryForObject(
                            eq(TransactionRollbackLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class)))
                    .thenReturn(0L);
        }

        private TransactionRollbackLabServiceImpl runnerCapturing(AtomicReference<UUID> captured) {
            return service((experiment, id) -> {
                captured.set(id);
                this.runId = id;
                return observation;
            });
        }

        private TransactionRollbackLabResult run(TransactionRollbackExperiment experiment) {
            return runnerCapturing(new AtomicReference<>()).run(experiment);
        }

        private TransactionRollbackLabServiceImpl service(RollbackRunner runner) {
            return new TransactionRollbackLabServiceImpl(jdbcTemplate, recorder, runner);
        }

        private void assertCleanupRan() {
            verify(jdbcTemplate).update(eq(TransactionRollbackLabServiceImpl.DELETE_RUN), eq(runId));
            verify(jdbcTemplate, times(1))
                    .queryForObject(eq(TransactionRollbackLabServiceImpl.COUNT_RUN), eq(Long.class), eq(runId));
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                    ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
            verify(recorder, times(expectedEvents)).record(captor.capture());
            return captor.getAllValues().stream()
                    .map(TraceEvent.TraceEventBuilder::build)
                    .toList();
        }
    }
}
