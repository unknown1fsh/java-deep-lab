package com.javadeeplab.database.optimistic.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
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

import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult;
import com.javadeeplab.database.optimistic.dto.OptimisticLockingLabResult.Calculation;
import com.javadeeplab.database.optimistic.model.OptimisticLockingExperiment;
import com.javadeeplab.database.optimistic.service.impl.OptimisticLockingLabServiceImpl.FinalState;
import com.javadeeplab.database.optimistic.service.impl.OptimisticLockingLabServiceImpl.Observation;
import com.javadeeplab.database.optimistic.service.impl.OptimisticLockingLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class OptimisticLockingLabServiceImplTest {

    private static final String LOCK_EXCEPTION = OptimisticLockingLabServiceImpl.OPTIMISTIC_LOCK_EXCEPTION;

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> OptimisticLockingExperiment.fromSlug("pessimistic"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Optimistic locking experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(OptimisticLockingExperiment.values())
                .extracting(OptimisticLockingExperiment::slug)
                .containsExactly("without-version", "with-version", "retry", "version-sql");
        assertThat(OptimisticLockingExperiment.values())
                .extracting(OptimisticLockingLabServiceImpl::methodName)
                .containsExactly("withoutVersion", "withVersion", "retry", "versionSql");
        for (OptimisticLockingExperiment experiment : OptimisticLockingExperiment.values()) {
            assertThat(OptimisticLockingExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedValuesAreHardCodedPerExperiment() {
        assertThat(OptimisticLockingLabServiceImpl.expectedAWrittenStock()).isEqualTo(7);
        assertThat(OptimisticLockingLabServiceImpl.expectedAWrittenVersion(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isZero();
        assertThat(OptimisticLockingLabServiceImpl.expectedAWrittenVersion(OptimisticLockingExperiment.WITH_VERSION))
                .isEqualTo(1);
        assertThat(OptimisticLockingLabServiceImpl.expectedAWrittenVersion(OptimisticLockingExperiment.RETRY))
                .isEqualTo(1);
        assertThat(OptimisticLockingLabServiceImpl.expectedAWrittenVersion(OptimisticLockingExperiment.VERSION_SQL))
                .isEqualTo(1);

        assertThat(OptimisticLockingLabServiceImpl.expectedBException(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isEqualTo(OptimisticLockingLabServiceImpl.NO_EXCEPTION);
        assertThat(OptimisticLockingLabServiceImpl.expectedBException(OptimisticLockingExperiment.WITH_VERSION))
                .isEqualTo(LOCK_EXCEPTION);
        assertThat(OptimisticLockingLabServiceImpl.expectedBException(OptimisticLockingExperiment.RETRY))
                .isEqualTo(LOCK_EXCEPTION);
        assertThat(OptimisticLockingLabServiceImpl.expectedBException(OptimisticLockingExperiment.VERSION_SQL))
                .isEqualTo(LOCK_EXCEPTION);

        assertThat(OptimisticLockingLabServiceImpl.expectedBAttempts(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isEqualTo(1);
        assertThat(OptimisticLockingLabServiceImpl.expectedBAttempts(OptimisticLockingExperiment.WITH_VERSION))
                .isEqualTo(1);
        assertThat(OptimisticLockingLabServiceImpl.expectedBAttempts(OptimisticLockingExperiment.RETRY))
                .isEqualTo(2);
        assertThat(OptimisticLockingLabServiceImpl.expectedBAttempts(OptimisticLockingExperiment.VERSION_SQL))
                .isEqualTo(1);

        assertThat(OptimisticLockingLabServiceImpl.expectedFinalStock(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isEqualTo(6);
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalStock(OptimisticLockingExperiment.WITH_VERSION))
                .isEqualTo(7);
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalStock(OptimisticLockingExperiment.RETRY))
                .isEqualTo(3);
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalStock(OptimisticLockingExperiment.VERSION_SQL))
                .isEqualTo(7);

        assertThat(OptimisticLockingLabServiceImpl.expectedFinalVersion(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isZero();
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalVersion(OptimisticLockingExperiment.WITH_VERSION))
                .isEqualTo(1);
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalVersion(OptimisticLockingExperiment.RETRY))
                .isEqualTo(2);
        assertThat(OptimisticLockingLabServiceImpl.expectedFinalVersion(OptimisticLockingExperiment.VERSION_SQL))
                .isEqualTo(1);

        assertThat(OptimisticLockingLabServiceImpl.expectedLostUpdate(OptimisticLockingExperiment.WITHOUT_VERSION))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.expectedLostUpdate(OptimisticLockingExperiment.WITH_VERSION))
                .isFalse();
        assertThat(OptimisticLockingLabServiceImpl.expectedLostUpdate(OptimisticLockingExperiment.RETRY))
                .isFalse();
        assertThat(OptimisticLockingLabServiceImpl.expectedLostUpdate(OptimisticLockingExperiment.VERSION_SQL))
                .isFalse();
    }

    @Test
    @Timeout(5)
    void sqlNormalizationDetectsTheVersionPredicateRegardlessOfCaseAndWhitespace() {
        assertThat(OptimisticLockingLabServiceImpl.normalizeSql("  UPDATE   lab_lk_stock\n SET stock = ? "))
                .isEqualTo("update lab_lk_stock set stock = ?");
        assertThat(OptimisticLockingLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(OptimisticLockingLabServiceImpl.usesVersionPredicate(
                        "update lab_lk_stock set product=?, stock=?, version=? where id=? and version=?"))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.usesVersionPredicate(
                        "UPDATE lab_lk_stock SET product = ?, stock = ?, version = ? WHERE id = ? AND VERSION = ?"))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.usesVersionPredicate(
                        "UPDATE lab_lk_stock SET product=?, stock=? WHERE id=?"))
                .isFalse();
        assertThat(OptimisticLockingLabServiceImpl.usesVersionPredicate(null)).isFalse();
        assertThat(OptimisticLockingLabServiceImpl.isOptimisticLockFailure("OptimisticLockException"))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.isOptimisticLockFailure("ObjectOptimisticLockingFailureException"))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.isOptimisticLockFailure("StaleObjectStateException"))
                .isTrue();
        assertThat(OptimisticLockingLabServiceImpl.isOptimisticLockFailure("none"))
                .isFalse();
        assertThat(OptimisticLockingLabServiceImpl.isOptimisticLockFailure(null))
                .isFalse();
    }

    @Test
    @Timeout(20)
    void withoutVersionLosesTheUpdateWithNoException() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        Observation observed = new Observation(
                10,
                0,
                10,
                0,
                7,
                0,
                OptimisticLockingLabServiceImpl.NO_EXCEPTION,
                1,
                null,
                null,
                null,
                null,
                List.of(
                        new Step("A", "A reads stock 10 version 0", Map.of("lockingStep", "A")),
                        new Step("B", "B reads stock 10 version 0", Map.of("lockingStep", "B")),
                        new Step("A", "A writes stock 7 version 0 and commits", Map.of("lockingStep", "A")),
                        new Step("B", "B writes stale stock 6 version 0 and commits", Map.of("lockingStep", "B"))));
        Fixture fixture = new Fixture(observed, new FinalState(6, 0));

        OptimisticLockingLabResult result =
                fixture.runnerCapturing(runId).run(OptimisticLockingExperiment.WITHOUT_VERSION);

        assertThat(result.experiment()).isEqualTo("without-version");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A read stock", "Integer", "10", "10", true),
                        new Calculation("A read version", "Integer", "0", "0", true),
                        new Calculation("B read stock", "Integer", "10", "10", true),
                        new Calculation("B read version", "Integer", "0", "0", true),
                        new Calculation("A written stock", "Integer", "7", "7", true),
                        new Calculation("A written version", "Integer", "0", "0", true),
                        new Calculation("B exception", "String", "none", "none", true),
                        new Calculation("B attempts", "Integer", "1", "1", true),
                        new Calculation("final stock", "Integer", "6", "6", true),
                        new Calculation("final version", "Integer", "0", "0", true),
                        new Calculation("lost update", "Boolean", "true", "true", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));

        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate)
                .queryForObject(
                        eq(OptimisticLockingLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(Object[].class));
        order.verify(jdbcTemplate).queryForMap(eq(OptimisticLockingLabServiceImpl.SELECT_FINAL), any(Object[].class));
        order.verify(jdbcTemplate).update(OptimisticLockingLabServiceImpl.DELETE_RUN, runId.get());
        order.verify(jdbcTemplate).queryForObject(OptimisticLockingLabServiceImpl.COUNT_RUN, Long.class, runId.get());

        List<TraceEvent> events = fixture.recordedEvents(6);
        assertNote(events.get(0), "withoutVersion", TraceStatus.SUCCESS);
        assertThat(events.get(0).title()).isEqualTo("A reads stock 10 version 0");
        assertThat(events.get(0).data()).containsOnlyKeys("lockingStep");
        assertThat(events.get(0).data()).containsEntry("lockingStep", "A");
        assertNote(events.get(3), "withoutVersion", TraceStatus.SUCCESS);
        assertThat(events.get(3).title()).isEqualTo("B writes stale stock 6 version 0 and commits");
        assertNote(events.get(4), "withoutVersion", TraceStatus.SUCCESS);
        assertThat(events.get(4).title()).isEqualTo("Fresh query after all writes: stock 6 version 0");
        assertThat(events.get(4).data()).containsOnlyKeys("lockingStep").containsEntry("lockingStep", "final");

        TraceEvent checked = events.get(5);
        assertNote(checked, "withoutVersion", TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked 12 optimistic locking facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(12).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        assertThat(calculationRows(checked).get(10))
                .containsEntry("expression", "lost update")
                .containsEntry("value", "true");
    }

    @Test
    @Timeout(20)
    void withVersionFailsTheStaleWriteAndKeepsStock7Version1() {
        Observation observed = new Observation(
                10,
                0,
                10,
                0,
                7,
                1,
                LOCK_EXCEPTION,
                1,
                null,
                null,
                null,
                null,
                List.of(
                        new Step("A", "A reads stock 10 version 0", Map.of("lockingStep", "A")),
                        new Step("B", "B reads stock 10 version 0", Map.of("lockingStep", "B")),
                        new Step("A", "A writes stock 7 version 1 and commits", Map.of("lockingStep", "A")),
                        new Step(
                                "B",
                                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                                Map.of("lockingStep", "B"))));
        Fixture fixture = new Fixture(observed, new FinalState(7, 1));

        OptimisticLockingLabResult result = fixture.run(OptimisticLockingExperiment.WITH_VERSION);

        assertThat(result.experiment()).isEqualTo("with-version");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A read stock", "Integer", "10", "10", true),
                        new Calculation("A read version", "Integer", "0", "0", true),
                        new Calculation("B read stock", "Integer", "10", "10", true),
                        new Calculation("B read version", "Integer", "0", "0", true),
                        new Calculation("A written stock", "Integer", "7", "7", true),
                        new Calculation("A written version", "Integer", "1", "1", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("B attempts", "Integer", "1", "1", true),
                        new Calculation("final stock", "Integer", "7", "7", true),
                        new Calculation("final version", "Integer", "1", "1", true),
                        new Calculation("lost update", "Boolean", "false", "false", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
        List<TraceEvent> events = fixture.recordedEvents(6);
        assertNote(events.get(3), "withVersion", TraceStatus.SUCCESS);
        assertThat(events.get(3).title())
                .isEqualTo("B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION);
        assertNote(events.get(5), "withVersion", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void retryReReadsStock7Version1AndCommitsStock3Version2InTwoAttempts() {
        Observation observed = new Observation(
                10,
                0,
                10,
                0,
                7,
                1,
                LOCK_EXCEPTION,
                2,
                7,
                1L,
                null,
                null,
                List.of(
                        new Step("A", "A reads stock 10 version 0", Map.of("lockingStep", "A")),
                        new Step("B", "B reads stock 10 version 0", Map.of("lockingStep", "B")),
                        new Step("A", "A writes stock 7 version 1 and commits", Map.of("lockingStep", "A")),
                        new Step(
                                "B",
                                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                                Map.of("lockingStep", "B")),
                        new Step("B", "B re-reads stock 7 version 1", Map.of("lockingStep", "B")),
                        new Step("B", "B writes stock 3 version 2 and commits", Map.of("lockingStep", "B"))));
        Fixture fixture = new Fixture(observed, new FinalState(3, 2));

        OptimisticLockingLabResult result = fixture.run(OptimisticLockingExperiment.RETRY);

        assertThat(result.experiment()).isEqualTo("retry");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A read stock", "Integer", "10", "10", true),
                        new Calculation("A read version", "Integer", "0", "0", true),
                        new Calculation("B read stock", "Integer", "10", "10", true),
                        new Calculation("B read version", "Integer", "0", "0", true),
                        new Calculation("A written stock", "Integer", "7", "7", true),
                        new Calculation("A written version", "Integer", "1", "1", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("B attempts", "Integer", "2", "2", true),
                        new Calculation("B re-read stock", "Integer", "7", "7", true),
                        new Calculation("B re-read version", "Integer", "1", "1", true),
                        new Calculation("final stock", "Integer", "3", "3", true),
                        new Calculation("final version", "Integer", "2", "2", true),
                        new Calculation("lost update", "Boolean", "false", "false", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
        List<TraceEvent> events = fixture.recordedEvents(8);
        assertNote(events.get(4), "retry", TraceStatus.SUCCESS);
        assertThat(events.get(4).title()).isEqualTo("B re-reads stock 7 version 1");
        assertThat(events.get(5).title()).isEqualTo("B writes stock 3 version 2 and commits");
        assertThat(events.get(6).title()).isEqualTo("Fresh query after all writes: stock 3 version 2");
        TraceEvent checked = events.get(7);
        assertNote(checked, "retry", TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked 14 optimistic locking facts; 0 differ from the observed results");
        assertThat(calculationRows(checked))
                .hasSize(14)
                .allSatisfy(row -> assertThat(row).containsEntry("exact", true));
    }

    @Test
    @Timeout(20)
    void versionSqlReportsZeroRowsUpdatedAndAVersionPredicate() {
        String sql = "update lab_lk_stock set product=?, stock=?, version=? where id=? and version=?";
        Map<String, Object> failedStepData =
                Map.of("lockingStep", "B", "versionPredicate", true, "sql", sql, "rowsUpdated", 0);
        Observation observed = new Observation(
                10,
                0,
                10,
                0,
                7,
                1,
                LOCK_EXCEPTION,
                1,
                null,
                null,
                sql,
                0,
                List.of(
                        new Step("A", "A reads stock 10 version 0", Map.of("lockingStep", "A")),
                        new Step("B", "B reads stock 10 version 0", Map.of("lockingStep", "B")),
                        new Step("A", "A writes stock 7 version 1 and commits", Map.of("lockingStep", "A")),
                        new Step(
                                "B",
                                "B writes stale stock 6 version 0 and fails with " + LOCK_EXCEPTION,
                                failedStepData)));
        Fixture fixture = new Fixture(observed, new FinalState(7, 1));

        OptimisticLockingLabResult result = fixture.run(OptimisticLockingExperiment.VERSION_SQL);

        assertThat(result.experiment()).isEqualTo("version-sql");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A read stock", "Integer", "10", "10", true),
                        new Calculation("A read version", "Integer", "0", "0", true),
                        new Calculation("B read stock", "Integer", "10", "10", true),
                        new Calculation("B read version", "Integer", "0", "0", true),
                        new Calculation("A written stock", "Integer", "7", "7", true),
                        new Calculation("A written version", "Integer", "1", "1", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("B attempts", "Integer", "1", "1", true),
                        new Calculation("rows updated by B", "Integer", "0", "0", true),
                        new Calculation("B update uses version predicate", "Boolean", "true", "true", true),
                        new Calculation("final stock", "Integer", "7", "7", true),
                        new Calculation("final version", "Integer", "1", "1", true),
                        new Calculation("lost update", "Boolean", "false", "false", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertCleanupRan();
        List<TraceEvent> events = fixture.recordedEvents(6);
        assertNote(events.get(3), "versionSql", TraceStatus.SUCCESS);
        assertThat(events.get(3).data())
                .containsOnlyKeys("lockingStep", "versionPredicate", "sql", "rowsUpdated")
                .containsEntry("lockingStep", "B")
                .containsEntry("versionPredicate", true)
                .containsEntry("sql", sql)
                .containsEntry("rowsUpdated", 0);
        TraceEvent checked = events.get(5);
        assertNote(checked, "versionSql", TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked 14 optimistic locking facts; 0 differ from the observed results");
        assertThat(calculationRows(checked))
                .hasSize(14)
                .allSatisfy(row -> assertThat(row).containsEntry("exact", true));
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Observation observed = new Observation(
                9,
                0,
                10,
                0,
                7,
                0,
                OptimisticLockingLabServiceImpl.NO_EXCEPTION,
                1,
                null,
                null,
                null,
                null,
                List.of(new Step("A", "A reads stock 9 version 0", Map.of("lockingStep", "A"))));
        Fixture fixture = new Fixture(observed, new FinalState(6, 0));

        OptimisticLockingLabResult result = fixture.run(OptimisticLockingExperiment.WITHOUT_VERSION);

        assertThat(result.calculations().get(0))
                .isEqualTo(new Calculation("A read stock", "Integer", "9", "10", false));
        TraceEvent checked = fixture.recordedEvents(3).get(2);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title())
                .isEqualTo("Checked 12 optimistic locking facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        OptimisticLockingLabServiceImpl.ExperimentRunner failing = (experiment, id, rowId) -> {
            runId.set(id);
            throw new IllegalStateException("runner failed");
        };
        OptimisticLockingLabServiceImpl service = new OptimisticLockingLabServiceImpl(jdbcTemplate, recorder, failing);
        when(jdbcTemplate.queryForObject(
                        eq(OptimisticLockingLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(Object[].class)))
                .thenReturn(1L);

        assertThatThrownBy(() -> service.run(OptimisticLockingExperiment.WITH_VERSION))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        verify(jdbcTemplate).update(OptimisticLockingLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never()).queryForMap(any(String.class), any(Object[].class));
        verify(jdbcTemplate, never())
                .queryForObject(eq(OptimisticLockingLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class));
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(OptimisticLockingLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    /** Mocked JdbcTemplate and TraceRecorder plus a stub runner for one service call. */
    private final class Fixture {

        private final Observation observation;
        private final FinalState finalState;
        private UUID runId;

        private Fixture(Observation observation, FinalState finalState) {
            this.observation = observation;
            this.finalState = finalState;
            when(jdbcTemplate.queryForObject(
                            eq(OptimisticLockingLabServiceImpl.INSERT_RETURNING_ID),
                            eq(Long.class),
                            any(Object[].class)))
                    .thenReturn(42L);
            when(jdbcTemplate.queryForMap(eq(OptimisticLockingLabServiceImpl.SELECT_FINAL), any(Object[].class)))
                    .thenReturn(Map.of("stock", finalState.stock(), "version", finalState.version()));
            when(jdbcTemplate.queryForObject(
                            eq(OptimisticLockingLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class)))
                    .thenReturn(0L);
        }

        private OptimisticLockingLabServiceImpl runnerCapturing(AtomicReference<UUID> captured) {
            return new OptimisticLockingLabServiceImpl(jdbcTemplate, recorder, (experiment, id, rowId) -> {
                captured.set(id);
                this.runId = id;
                return observation;
            });
        }

        private OptimisticLockingLabResult run(OptimisticLockingExperiment experiment) {
            return runnerCapturing(new AtomicReference<>()).run(experiment);
        }

        private void assertCleanupRan() {
            verify(jdbcTemplate).update(eq(OptimisticLockingLabServiceImpl.DELETE_RUN), eq(runId));
            verify(jdbcTemplate, times(1))
                    .queryForObject(eq(OptimisticLockingLabServiceImpl.COUNT_RUN), eq(Long.class), eq(runId));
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
