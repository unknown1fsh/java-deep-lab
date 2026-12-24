package com.javadeeplab.database.propagation.service.impl;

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

import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult;
import com.javadeeplab.database.propagation.dto.TransactionPropagationLabResult.Calculation;
import com.javadeeplab.database.propagation.model.TransactionPropagationExperiment;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationLabServiceImpl.Observation;
import com.javadeeplab.database.propagation.service.impl.TransactionPropagationLabServiceImpl.PropagationRunner;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class TransactionPropagationLabServiceImplTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> TransactionPropagationExperiment.fromSlug("round-trip"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Propagation experiment");
    }

    @Test
    @Timeout(5)
    void everyPropagationTypeHasASlugAndAMethodName() {
        assertThat(TransactionPropagationExperiment.values())
                .extracting(TransactionPropagationExperiment::slug)
                .containsExactly(
                        "required", "supports", "mandatory", "requires-new", "not-supported", "never", "nested");
        assertThat(TransactionPropagationExperiment.values())
                .extracting(TransactionPropagationLabServiceImpl::methodName)
                .containsExactly("required", "supports", "mandatory", "requiresNew", "notSupported", "never", "nested");
        for (TransactionPropagationExperiment experiment : TransactionPropagationExperiment.values()) {
            assertThat(TransactionPropagationExperiment.fromSlug(experiment.slug()))
                    .isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(20)
    void requiredReportsJoinedTransactionWithNoSurvivingRows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        Fixture fixture = new Fixture(new Observation(true, true, true, false, "none"), List.of());
        TransactionPropagationLabResult result =
                fixture.runnerCapturing(runId).run(TransactionPropagationExperiment.REQUIRED);

        assertThat(result.experiment()).isEqualTo("required");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "true", "true", true),
                        new Calculation("inner joined outer", "Boolean", "true", "true", true),
                        new Calculation("inner new transaction", "Boolean", "false", "false", true),
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));

        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate)
                .queryForList(TransactionPropagationLabServiceImpl.SELECT_LABELS, String.class, runId.get());
        order.verify(jdbcTemplate).update(TransactionPropagationLabServiceImpl.DELETE_RUN, runId.get());
        order.verify(jdbcTemplate)
                .queryForObject(TransactionPropagationLabServiceImpl.COUNT_RUN, Long.class, runId.get());

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent observed = events.get(0);
        assertNote(observed, "required", TraceStatus.SUCCESS);
        assertThat(observed.title())
                .isEqualTo("Propagation experiment required: inner transaction active=true, exception=none,"
                        + " 0 row(s) survived");
        assertThat(observed.explanation()).isNotBlank();
        assertThat(observed.data()).containsOnlyKeys("propagation");
        Map<String, Object> propagation = propagation(observed);
        assertThat(propagation)
                .containsOnlyKeys(
                        "experiment",
                        "innerMethodRan",
                        "innerTransactionActive",
                        "innerJoinedOuter",
                        "innerNewTransaction",
                        "exception",
                        "survivingRows",
                        "survivingLabels")
                .containsEntry("experiment", "required")
                .containsEntry("innerMethodRan", true)
                .containsEntry("innerTransactionActive", true)
                .containsEntry("innerJoinedOuter", true)
                .containsEntry("innerNewTransaction", false)
                .containsEntry("exception", "none")
                .containsEntry("survivingRows", 0)
                .containsEntry("survivingLabels", List.of());

        TraceEvent checked = events.get(1);
        assertNote(checked, "required", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 propagation facts; 0 differ from the observed results");
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(7).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void supportsWithoutOuterTransactionAutoCommitsTheInnerRow() {
        Fixture fixture = new Fixture(new Observation(true, false, false, false, "none"), List.of("inner"));

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.SUPPORTS);

        assertThat(result.experiment()).isEqualTo("supports");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "false", "false", true),
                        new Calculation("inner new transaction", "Boolean", "false", "false", true),
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "inner", "inner", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void mandatoryWithoutOuterTransactionIsRejectedBeforeWriting() {
        Fixture fixture =
                new Fixture(new Observation(false, false, false, false, "IllegalTransactionStateException"), List.of());

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.MANDATORY);

        assertThat(result.experiment()).isEqualTo("mandatory");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "false", "false", true),
                        new Calculation(
                                "exception",
                                "String",
                                "IllegalTransactionStateException",
                                "IllegalTransactionStateException",
                                true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void requiresNewKeepsTheInnerRowWhenTheOuterRollsBack() {
        Fixture fixture = new Fixture(new Observation(true, true, false, true, "none"), List.of("inner"));

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.REQUIRES_NEW);

        assertThat(result.experiment()).isEqualTo("requires-new");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "true", "true", true),
                        new Calculation("inner joined outer", "Boolean", "false", "false", true),
                        new Calculation("inner new transaction", "Boolean", "true", "true", true),
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "inner", "inner", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void notSupportedSuspendsTheOuterTransactionAndAutoCommitsTheInnerRow() {
        Fixture fixture = new Fixture(new Observation(true, false, false, false, "none"), List.of("inner"));

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.NOT_SUPPORTED);

        assertThat(result.experiment()).isEqualTo("not-supported");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "false", "false", true),
                        new Calculation("inner joined outer", "Boolean", "false", "false", true),
                        new Calculation("inner new transaction", "Boolean", "false", "false", true),
                        new Calculation("exception", "String", "none", "none", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "inner", "inner", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void neverInsideAnOuterTransactionThrowsAndRollsBackEverything() {
        Fixture fixture =
                new Fixture(new Observation(false, false, false, false, "IllegalTransactionStateException"), List.of());

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.NEVER);

        assertThat(result.experiment()).isEqualTo("never");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "false", "false", true),
                        new Calculation("inner joined outer", "Boolean", "false", "false", true),
                        new Calculation("inner new transaction", "Boolean", "false", "false", true),
                        new Calculation(
                                "exception",
                                "String",
                                "IllegalTransactionStateException",
                                "IllegalTransactionStateException",
                                true),
                        new Calculation("surviving rows", "Integer", "0", "0", true),
                        new Calculation("surviving labels", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void nestedRollsBackTheSavepointAndKeepsOnlyTheOuterRow() {
        Fixture fixture =
                new Fixture(new Observation(true, true, true, false, "IllegalStateException"), List.of("outer"));

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.NESTED);

        assertThat(result.experiment()).isEqualTo("nested");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("inner transaction active", "Boolean", "true", "true", true),
                        new Calculation("inner joined outer", "Boolean", "true", "true", true),
                        new Calculation("inner new transaction", "Boolean", "false", "false", true),
                        new Calculation("exception", "String", "IllegalStateException", "IllegalStateException", true),
                        new Calculation("surviving rows", "Integer", "1", "1", true),
                        new Calculation("surviving labels", "String", "outer", "outer", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Fixture fixture = new Fixture(new Observation(true, false, true, false, "none"), List.of());

        TransactionPropagationLabResult result = fixture.run(TransactionPropagationExperiment.REQUIRED);

        assertThat(result.calculations().get(0))
                .isEqualTo(new Calculation("inner transaction active", "Boolean", "false", "true", false));
        TraceEvent checked = fixture.recordedEvents(2).get(1);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 7 propagation facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        PropagationRunner failing = (experiment, id) -> {
            runId.set(id);
            throw new IllegalStateException("child context failed");
        };
        TransactionPropagationLabServiceImpl service =
                new TransactionPropagationLabServiceImpl(jdbcTemplate, recorder, failing);

        assertThatThrownBy(() -> service.run(TransactionPropagationExperiment.REQUIRED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("child context failed");

        verify(jdbcTemplate).update(TransactionPropagationLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never()).queryForList(anyString(), eq(String.class), any(Object[].class));
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(TransactionPropagationLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> propagation(TraceEvent event) {
        return (Map<String, Object>) event.data().get("propagation");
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
                            eq(TransactionPropagationLabServiceImpl.SELECT_LABELS),
                            eq(String.class),
                            any(Object[].class)))
                    .thenReturn(survivingLabels);
            when(jdbcTemplate.queryForObject(
                            eq(TransactionPropagationLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class)))
                    .thenReturn(0L);
        }

        private TransactionPropagationLabServiceImpl runnerCapturing(AtomicReference<UUID> captured) {
            return service((experiment, id) -> {
                captured.set(id);
                this.runId = id;
                return observation;
            });
        }

        private TransactionPropagationLabResult run(TransactionPropagationExperiment experiment) {
            return runnerCapturing(new AtomicReference<>()).run(experiment);
        }

        private TransactionPropagationLabServiceImpl service(PropagationRunner runner) {
            return new TransactionPropagationLabServiceImpl(jdbcTemplate, recorder, runner);
        }

        private void assertCleanupRan() {
            verify(jdbcTemplate).update(eq(TransactionPropagationLabServiceImpl.DELETE_RUN), eq(runId));
            verify(jdbcTemplate, times(1))
                    .queryForObject(eq(TransactionPropagationLabServiceImpl.COUNT_RUN), eq(Long.class), eq(runId));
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
