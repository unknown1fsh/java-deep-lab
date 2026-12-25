package com.javadeeplab.database.isolation.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult;
import com.javadeeplab.database.isolation.dto.TransactionIsolationLabResult.Calculation;
import com.javadeeplab.database.isolation.model.TransactionIsolationExperiment;
import com.javadeeplab.database.isolation.service.impl.TransactionIsolationLabServiceImpl.ExperimentRunner;
import com.javadeeplab.database.isolation.service.impl.TransactionIsolationLabServiceImpl.Observation;
import com.javadeeplab.database.isolation.service.impl.TransactionIsolationLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class TransactionIsolationLabServiceImplTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> TransactionIsolationExperiment.fromSlug("round-trip"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Isolation experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationExperiment::slug)
                .containsExactly(
                        "dirty-read",
                        "non-repeatable-read-committed",
                        "non-repeatable-read-repeatable",
                        "phantom-read-committed",
                        "phantom-read-repeatable",
                        "lost-update-committed",
                        "lost-update-repeatable",
                        "write-skew-repeatable",
                        "write-skew-serializable");
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationLabServiceImpl::methodName)
                .containsExactly(
                        "dirtyRead",
                        "nonRepeatableReadCommitted",
                        "nonRepeatableReadRepeatable",
                        "phantomReadCommitted",
                        "phantomReadRepeatable",
                        "lostUpdateCommitted",
                        "lostUpdateRepeatable",
                        "writeSkewRepeatable",
                        "writeSkewSerializable");
        for (TransactionIsolationExperiment experiment : TransactionIsolationExperiment.values()) {
            assertThat(TransactionIsolationExperiment.fromSlug(experiment.slug()))
                    .isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedIsolationLevelsFollowPostgreSqlDefaults() {
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationLabServiceImpl::expectedAIsolation)
                .containsExactly(
                        "READ UNCOMMITTED",
                        "READ COMMITTED",
                        "REPEATABLE READ",
                        "READ COMMITTED",
                        "REPEATABLE READ",
                        "READ COMMITTED",
                        "REPEATABLE READ",
                        "REPEATABLE READ",
                        "SERIALIZABLE");
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationLabServiceImpl::expectedBIsolation)
                .containsExactly(
                        "READ COMMITTED",
                        "READ COMMITTED",
                        "READ COMMITTED",
                        "READ COMMITTED",
                        "READ COMMITTED",
                        "READ COMMITTED",
                        "REPEATABLE READ",
                        "REPEATABLE READ",
                        "SERIALIZABLE");
        assertThat(TransactionIsolationLabServiceImpl.aIsolationLevel(TransactionIsolationExperiment.DIRTY_READ))
                .isEqualTo(java.sql.Connection.TRANSACTION_READ_UNCOMMITTED);
        assertThat(TransactionIsolationLabServiceImpl.aIsolationLevel(
                        TransactionIsolationExperiment.WRITE_SKEW_SERIALIZABLE))
                .isEqualTo(java.sql.Connection.TRANSACTION_SERIALIZABLE);
        assertThat(TransactionIsolationLabServiceImpl.isolationName(java.sql.Connection.TRANSACTION_READ_COMMITTED))
                .isEqualTo("READ COMMITTED");
        assertThat(TransactionIsolationLabServiceImpl.isolationName(Integer.MAX_VALUE))
                .isEqualTo("UNKNOWN");
    }

    @Test
    @Timeout(5)
    void expectedAnomaliesAndSqlStatesAreHardCodedPerExperiment() {
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationLabServiceImpl::expectedAnomaly)
                .containsExactly(false, true, false, true, false, true, false, true, false);
        assertThat(TransactionIsolationExperiment.values())
                .extracting(TransactionIsolationLabServiceImpl::expectedSqlState)
                .containsExactly("none", "none", "none", "none", "none", "none", "40001", "none", "40001");
    }

    @Test
    @Timeout(5)
    void expectedValuesDescribeEveryExperiment() {
        assertThat(TransactionIsolationLabServiceImpl.expectedFirstRead(TransactionIsolationExperiment.DIRTY_READ))
                .isEqualTo(100);
        assertThat(TransactionIsolationLabServiceImpl.expectedFirstRead(
                        TransactionIsolationExperiment.PHANTOM_READ_COMMITTED))
                .isEqualTo(2);
        assertThat(TransactionIsolationLabServiceImpl.expectedFirstRead(
                        TransactionIsolationExperiment.WRITE_SKEW_REPEATABLE))
                .isEqualTo(2);
        assertThat(TransactionIsolationLabServiceImpl.expectedSecondRead(
                        TransactionIsolationExperiment.NON_REPEATABLE_READ_COMMITTED))
                .isEqualTo(200);
        assertThat(TransactionIsolationLabServiceImpl.expectedSecondRead(
                        TransactionIsolationExperiment.NON_REPEATABLE_READ_REPEATABLE))
                .isEqualTo(100);
        assertThat(TransactionIsolationLabServiceImpl.expectedSecondRead(
                        TransactionIsolationExperiment.PHANTOM_READ_COMMITTED))
                .isEqualTo(3);
        assertThat(TransactionIsolationLabServiceImpl.expectedSecondRead(
                        TransactionIsolationExperiment.PHANTOM_READ_REPEATABLE))
                .isEqualTo(2);
        assertThat(TransactionIsolationLabServiceImpl.expectedFinalValue(
                        TransactionIsolationExperiment.LOST_UPDATE_COMMITTED))
                .isEqualTo(120);
        assertThat(TransactionIsolationLabServiceImpl.expectedFinalValue(
                        TransactionIsolationExperiment.LOST_UPDATE_REPEATABLE))
                .isEqualTo(110);
        assertThat(TransactionIsolationLabServiceImpl.expectedFinalValue(
                        TransactionIsolationExperiment.WRITE_SKEW_REPEATABLE))
                .isEqualTo(0);
        assertThat(TransactionIsolationLabServiceImpl.expectedFinalValue(
                        TransactionIsolationExperiment.WRITE_SKEW_SERIALIZABLE))
                .isEqualTo(1);
        assertThat(TransactionIsolationLabServiceImpl.expectedBRead(
                        TransactionIsolationExperiment.LOST_UPDATE_COMMITTED))
                .isEqualTo(100);
        assertThat(TransactionIsolationLabServiceImpl.expectedBRead(
                        TransactionIsolationExperiment.WRITE_SKEW_SERIALIZABLE))
                .isEqualTo(2);
    }

    @Test
    @Timeout(5)
    void sqlStateIsReadFromTheExceptionOrItsCauseChain() {
        assertThat(TransactionIsolationLabServiceImpl.sqlState(new SQLException("conflict", "40001")))
                .isEqualTo("40001");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(
                        new IllegalStateException("wrapped", new SQLException("could not serialize", "40001"))))
                .isEqualTo("40001");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(
                        new SQLException("no state", null, 0, new SQLException("duplicate", "23505"))))
                .isEqualTo("23505");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(new SQLException("no state")))
                .isEqualTo("none");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(new SQLException("blank", "  ")))
                .isEqualTo("none");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(new RuntimeException("plain")))
                .isEqualTo("none");
        assertThat(TransactionIsolationLabServiceImpl.sqlState(null)).isEqualTo("none");
    }

    @Test
    @Timeout(20)
    void dirtyReadReportsNoAnomalyBecausePostgreSqlRunsReadUncommittedAsReadCommitted() {
        Fixture fixture = new Fixture();
        TransactionIsolationLabResult result = fixture.run(TransactionIsolationExperiment.DIRTY_READ);

        assertThat(result.experiment()).isEqualTo("dirty-read");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A isolation level", "String", "READ UNCOMMITTED", "READ UNCOMMITTED", true),
                        new Calculation("B isolation level", "String", "READ COMMITTED", "READ COMMITTED", true),
                        new Calculation("A read", "Integer", "100", "100", true),
                        new Calculation("anomaly observed", "Boolean", "false", "false", true),
                        new Calculation("SQLSTATE", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup(TransactionIsolationExperiment.DIRTY_READ);
    }

    @Test
    @Timeout(20)
    void lostUpdateRepeatableReportsSqlState40001AndFinalBalance110() {
        Fixture fixture = new Fixture();
        TransactionIsolationLabResult result = fixture.run(TransactionIsolationExperiment.LOST_UPDATE_REPEATABLE);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A isolation level", "String", "REPEATABLE READ", "REPEATABLE READ", true),
                        new Calculation("B isolation level", "String", "REPEATABLE READ", "REPEATABLE READ", true),
                        new Calculation("A read", "Integer", "100", "100", true),
                        new Calculation("B read", "Integer", "100", "100", true),
                        new Calculation("final balance", "Integer", "110", "110", true),
                        new Calculation("anomaly observed", "Boolean", "false", "false", true),
                        new Calculation("SQLSTATE", "String", "40001", "40001", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup(TransactionIsolationExperiment.LOST_UPDATE_REPEATABLE);
    }

    @Test
    @Timeout(20)
    void writeSkewSerializableReportsOneDoctorStillOnCall() {
        Fixture fixture = new Fixture();
        TransactionIsolationLabResult result = fixture.run(TransactionIsolationExperiment.WRITE_SKEW_SERIALIZABLE);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("A isolation level", "String", "SERIALIZABLE", "SERIALIZABLE", true),
                        new Calculation("B isolation level", "String", "SERIALIZABLE", "SERIALIZABLE", true),
                        new Calculation("A on-call count", "Integer", "2", "2", true),
                        new Calculation("B on-call count", "Integer", "2", "2", true),
                        new Calculation("final on-call count", "Integer", "1", "1", true),
                        new Calculation("anomaly observed", "Boolean", "false", "false", true),
                        new Calculation("SQLSTATE", "String", "40001", "40001", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup(TransactionIsolationExperiment.WRITE_SKEW_SERIALIZABLE);
    }

    @Test
    @Timeout(20)
    void everyExperimentChecksItsRowsAgainstExactExpectedValues() {
        Fixture fixture = new Fixture();
        for (TransactionIsolationExperiment experiment : TransactionIsolationExperiment.values()) {
            TransactionIsolationLabResult result = fixture.run(experiment);
            assertThat(result.experiment()).isEqualTo(experiment.slug());
            assertThat(result.calculations())
                    .allSatisfy(row -> assertThat(row.exact()).isTrue());
            int expectedRows = switch (experiment) {
                case DIRTY_READ -> 6;
                case NON_REPEATABLE_READ_COMMITTED,
                        NON_REPEATABLE_READ_REPEATABLE,
                        PHANTOM_READ_COMMITTED,
                        PHANTOM_READ_REPEATABLE -> 7;
                case LOST_UPDATE_COMMITTED, LOST_UPDATE_REPEATABLE, WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> 8;
            };
            assertThat(result.calculations()).hasSize(expectedRows);
        }
    }

    @Test
    @Timeout(20)
    void recordsOneObservedNotePerStepAndAFinalCheckedNote() {
        Fixture fixture = new Fixture();
        fixture.run(TransactionIsolationExperiment.DIRTY_READ);

        List<TraceEvent> events = fixture.recordedEvents(7);
        for (int i = 0; i < 6; i++) {
            TraceEvent step = events.get(i);
            assertThat(step.eventType()).isEqualTo(EventType.NOTE);
            assertThat(step.layer()).isEqualTo(Layer.SERVICE);
            assertThat(step.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(step.className()).isEqualTo(TransactionIsolationLabServiceImpl.class.getName());
            assertThat(step.methodName()).isEqualTo("dirtyRead");
            assertThat(step.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(step.data()).containsOnlyKeys("isolationStep");
        }
        assertThat(events.get(0).title()).isEqualTo("A begins at READ UNCOMMITTED");
        assertThat(events.get(1).title()).isEqualTo("B begins at READ COMMITTED");
        assertThat(events.get(2).title()).isEqualTo("B updates balance to 500 without committing");
        assertThat(events.get(3).title()).isEqualTo("A reads 100");
        assertThat(events.get(4).title()).isEqualTo("B rolls back");
        assertThat(events.get(5).title()).isEqualTo("A commits");

        TraceEvent checked = events.get(6);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.methodName()).isEqualTo("dirtyRead");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 6 isolation facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(6).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Fixture fixture = new Fixture(new Observation(
                "REPEATABLE READ",
                "READ COMMITTED",
                100,
                200,
                null,
                200,
                false,
                "none",
                List.of(new Step("A", "A reads 100"), new Step("A", "A reads 200"))));

        TransactionIsolationLabResult result =
                fixture.run(TransactionIsolationExperiment.NON_REPEATABLE_READ_COMMITTED);

        assertThat(result.calculations())
                .filteredOn(row -> !row.exact())
                .extracting(Calculation::expression)
                .containsExactly("A isolation level", "anomaly observed");
        TraceEvent checked = fixture.recordedEvents(3).get(2);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 7 isolation facts; 2 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        ExperimentRunner failing = (experiment, id) -> {
            runId.set(id);
            throw new IllegalStateException("database gone");
        };
        TransactionIsolationLabServiceImpl service =
                new TransactionIsolationLabServiceImpl(jdbcTemplate, recorder, failing);

        assertThatThrownBy(() -> service.run(TransactionIsolationExperiment.DIRTY_READ))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("database gone");

        verify(jdbcTemplate).update(eq(TransactionIsolationLabServiceImpl.DELETE_RUN), eq(runId.get()));
        verify(jdbcTemplate, never())
                .queryForObject(eq(TransactionIsolationLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class));
        verifyNoInteractions(recorder);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    /** Mocked JdbcTemplate and TraceRecorder plus an observation per experiment or one fixed observation. */
    private final class Fixture {

        private final Observation fixedObservation;

        private Fixture() {
            this.fixedObservation = null;
            when(jdbcTemplate.queryForObject(
                            eq(TransactionIsolationLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class)))
                    .thenReturn(0L);
        }

        private Fixture(Observation fixedObservation) {
            this.fixedObservation = fixedObservation;
            when(jdbcTemplate.queryForObject(
                            eq(TransactionIsolationLabServiceImpl.COUNT_RUN), eq(Long.class), any(Object[].class)))
                    .thenReturn(0L);
        }

        private TransactionIsolationLabResult run(TransactionIsolationExperiment experiment) {
            ExperimentRunner runner =
                    (requested, id) -> fixedObservation != null ? fixedObservation : exactObservation(requested);
            return new TransactionIsolationLabServiceImpl(jdbcTemplate, recorder, runner).run(experiment);
        }

        private void assertSeedAndCleanup(TransactionIsolationExperiment experiment) {
            ArgumentCaptor<Object> runIdCaptor = ArgumentCaptor.forClass(Object.class);
            verify(jdbcTemplate, times(seedRowCount(experiment)))
                    .update(
                            eq(TransactionIsolationLabServiceImpl.INSERT_ROW),
                            runIdCaptor.capture(),
                            anyString(),
                            any(Object.class),
                            any(Boolean.class));
            UUID runId = (UUID) runIdCaptor.getValue();
            verify(jdbcTemplate).update(eq(TransactionIsolationLabServiceImpl.DELETE_RUN), eq(runId));
            verify(jdbcTemplate)
                    .queryForObject(eq(TransactionIsolationLabServiceImpl.COUNT_RUN), eq(Long.class), eq(runId));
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

    private static int seedRowCount(TransactionIsolationExperiment experiment) {
        return switch (experiment) {
            case PHANTOM_READ_COMMITTED, PHANTOM_READ_REPEATABLE, WRITE_SKEW_REPEATABLE, WRITE_SKEW_SERIALIZABLE -> 2;
            case DIRTY_READ,
                    NON_REPEATABLE_READ_COMMITTED,
                    NON_REPEATABLE_READ_REPEATABLE,
                    LOST_UPDATE_COMMITTED,
                    LOST_UPDATE_REPEATABLE -> 1;
        };
    }

    private static Observation exactObservation(TransactionIsolationExperiment experiment) {
        List<Step> steps = List.of(new Step("A", "step"));
        return switch (experiment) {
            case DIRTY_READ ->
                new Observation(
                        "READ UNCOMMITTED",
                        "READ COMMITTED",
                        100,
                        null,
                        null,
                        100,
                        false,
                        "none",
                        List.of(
                                new Step("A", "A begins at READ UNCOMMITTED"),
                                new Step("B", "B begins at READ COMMITTED"),
                                new Step("B", "B updates balance to 500 without committing"),
                                new Step("A", "A reads 100"),
                                new Step("B", "B rolls back"),
                                new Step("A", "A commits")));
            case NON_REPEATABLE_READ_COMMITTED ->
                new Observation("READ COMMITTED", "READ COMMITTED", 100, 200, null, 200, true, "none", steps);
            case NON_REPEATABLE_READ_REPEATABLE ->
                new Observation("REPEATABLE READ", "READ COMMITTED", 100, 100, null, 100, false, "none", steps);
            case PHANTOM_READ_COMMITTED ->
                new Observation("READ COMMITTED", "READ COMMITTED", 2, 3, null, 3, true, "none", steps);
            case PHANTOM_READ_REPEATABLE ->
                new Observation("REPEATABLE READ", "READ COMMITTED", 2, 2, null, 2, false, "none", steps);
            case LOST_UPDATE_COMMITTED ->
                new Observation("READ COMMITTED", "READ COMMITTED", 100, null, 100, 120, true, "none", steps);
            case LOST_UPDATE_REPEATABLE ->
                new Observation("REPEATABLE READ", "REPEATABLE READ", 100, null, 100, 110, false, "40001", steps);
            case WRITE_SKEW_REPEATABLE ->
                new Observation("REPEATABLE READ", "REPEATABLE READ", 2, null, 2, 0, true, "none", steps);
            case WRITE_SKEW_SERIALIZABLE ->
                new Observation("SERIALIZABLE", "SERIALIZABLE", 2, null, 2, 1, false, "40001", steps);
        };
    }
}
