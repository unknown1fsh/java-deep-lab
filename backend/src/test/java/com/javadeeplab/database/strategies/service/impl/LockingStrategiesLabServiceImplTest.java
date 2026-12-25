package com.javadeeplab.database.strategies.service.impl;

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

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.ArgumentMatchers;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult;
import com.javadeeplab.database.strategies.dto.LockingStrategiesLabResult.Calculation;
import com.javadeeplab.database.strategies.model.LockingStrategiesExperiment;
import com.javadeeplab.database.strategies.service.impl.LockingStrategiesLabServiceImpl.Observation;
import com.javadeeplab.database.strategies.service.impl.LockingStrategiesLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class LockingStrategiesLabServiceImplTest {

    private static final String COMMITTED = LockingStrategiesLabServiceImpl.COMMITTED;
    private static final String REJECTED = LockingStrategiesLabServiceImpl.REJECTED;
    private static final String NO_SQLSTATE = LockingStrategiesLabServiceImpl.NO_SQLSTATE;

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> LockingStrategiesExperiment.fromSlug("optimistic-locking"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Locking strategies experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(LockingStrategiesExperiment.values())
                .extracting(LockingStrategiesExperiment::slug)
                .containsExactly(
                        "no-lock",
                        "atomic-update",
                        "optimistic-version",
                        "optimistic-retry",
                        "pessimistic-nowait",
                        "repeatable-read",
                        "serializable",
                        "advisory-lock",
                        "compare");
        assertThat(LockingStrategiesExperiment.values())
                .extracting(LockingStrategiesLabServiceImpl::methodName)
                .containsExactly(
                        "noLock",
                        "atomicUpdate",
                        "optimisticVersion",
                        "optimisticRetry",
                        "pessimisticNowait",
                        "repeatableRead",
                        "serializable",
                        "advisoryLock",
                        "compare");
        for (LockingStrategiesExperiment experiment : LockingStrategiesExperiment.values()) {
            assertThat(LockingStrategiesExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedValuesAreHardCodedPerExperiment() {
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.NO_LOCK))
                .isEqualTo(6);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.ATOMIC_UPDATE))
                .isEqualTo(3);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.OPTIMISTIC_VERSION))
                .isEqualTo(7);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.OPTIMISTIC_RETRY))
                .isEqualTo(3);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.PESSIMISTIC_NOWAIT))
                .isEqualTo(7);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.REPEATABLE_READ))
                .isEqualTo(7);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.SERIALIZABLE))
                .isEqualTo(7);
        assertThat(LockingStrategiesLabServiceImpl.expectedFinalStock(LockingStrategiesExperiment.ADVISORY_LOCK))
                .isEqualTo(7);

        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.NO_LOCK))
                .isEqualTo(COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.ATOMIC_UPDATE))
                .isEqualTo(COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.OPTIMISTIC_VERSION))
                .isEqualTo(REJECTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.OPTIMISTIC_RETRY))
                .isEqualTo(COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.PESSIMISTIC_NOWAIT))
                .isEqualTo(REJECTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.REPEATABLE_READ))
                .isEqualTo(REJECTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.SERIALIZABLE))
                .isEqualTo(REJECTED);
        assertThat(LockingStrategiesLabServiceImpl.expectedBOutcome(LockingStrategiesExperiment.ADVISORY_LOCK))
                .isEqualTo(REJECTED);

        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.NO_LOCK))
                .isEqualTo(NO_SQLSTATE);
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.ATOMIC_UPDATE))
                .isEqualTo(NO_SQLSTATE);
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.OPTIMISTIC_VERSION))
                .isEqualTo(NO_SQLSTATE);
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.OPTIMISTIC_RETRY))
                .isEqualTo(NO_SQLSTATE);
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.PESSIMISTIC_NOWAIT))
                .isEqualTo("55P03");
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.REPEATABLE_READ))
                .isEqualTo("40001");
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.SERIALIZABLE))
                .isEqualTo("40001");
        assertThat(LockingStrategiesLabServiceImpl.expectedBSqlState(LockingStrategiesExperiment.ADVISORY_LOCK))
                .isEqualTo(NO_SQLSTATE);

        for (LockingStrategiesExperiment experiment : LockingStrategiesLabServiceImpl.STRATEGIES) {
            assertThat(LockingStrategiesLabServiceImpl.expectedLostUpdate(experiment))
                    .isEqualTo(experiment == LockingStrategiesExperiment.NO_LOCK);
            assertThat(LockingStrategiesLabServiceImpl.expectedBRetries(experiment))
                    .isEqualTo(experiment == LockingStrategiesExperiment.OPTIMISTIC_RETRY ? 1 : 0);
            assertThat(LockingStrategiesLabServiceImpl.expectedBRowsUpdated(experiment))
                    .isEqualTo(
                            switch (experiment) {
                                case NO_LOCK, ATOMIC_UPDATE, OPTIMISTIC_RETRY -> 1;
                                default -> 0;
                            });
        }
    }

    @Test
    @Timeout(5)
    void compareHasNoSingleExpectedValue() {
        for (java.util.function.Function<LockingStrategiesExperiment, ?> accessor :
                List.<java.util.function.Function<LockingStrategiesExperiment, ?>>of(
                        LockingStrategiesLabServiceImpl::expectedFinalStock,
                        LockingStrategiesLabServiceImpl::expectedBOutcome,
                        LockingStrategiesLabServiceImpl::expectedBSqlState,
                        LockingStrategiesLabServiceImpl::expectedBRetries,
                        LockingStrategiesLabServiceImpl::expectedBRowsUpdated,
                        LockingStrategiesLabServiceImpl::isolationLevel)) {
            assertThatThrownBy(() -> accessor.apply(LockingStrategiesExperiment.COMPARE))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @Timeout(5)
    void isolationLevelsAreReadCommittedExceptForTheSnapshotStrategies() {
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.NO_LOCK))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.ATOMIC_UPDATE))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.OPTIMISTIC_VERSION))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.OPTIMISTIC_RETRY))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.PESSIMISTIC_NOWAIT))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.ADVISORY_LOCK))
                .isEqualTo(Connection.TRANSACTION_READ_COMMITTED);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.REPEATABLE_READ))
                .isEqualTo(Connection.TRANSACTION_REPEATABLE_READ);
        assertThat(LockingStrategiesLabServiceImpl.isolationLevel(LockingStrategiesExperiment.SERIALIZABLE))
                .isEqualTo(Connection.TRANSACTION_SERIALIZABLE);
        assertThat(LockingStrategiesLabServiceImpl.isolationName(Connection.TRANSACTION_READ_COMMITTED))
                .isEqualTo("READ COMMITTED");
        assertThat(LockingStrategiesLabServiceImpl.isolationName(Connection.TRANSACTION_REPEATABLE_READ))
                .isEqualTo("REPEATABLE READ");
        assertThat(LockingStrategiesLabServiceImpl.isolationName(Connection.TRANSACTION_SERIALIZABLE))
                .isEqualTo("SERIALIZABLE");
        assertThat(LockingStrategiesLabServiceImpl.isolationName(Connection.TRANSACTION_READ_UNCOMMITTED))
                .isEqualTo("READ UNCOMMITTED");
    }

    @Test
    @Timeout(5)
    void sqlHelpersRecogniseLabStatements() {
        assertThat(LockingStrategiesLabServiceImpl.normalizeSql("  SELECT *\n FROM lab_lk_stock\t FOR UPDATE "))
                .isEqualTo("select * from lab_lk_stock for update");
        assertThat(LockingStrategiesLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(LockingStrategiesLabServiceImpl.isLabStatement(
                        LockingStrategiesLabServiceImpl.SELECT_FOR_UPDATE_NOWAIT))
                .isTrue();
        assertThat(LockingStrategiesLabServiceImpl.isLabStatement("SELECT pg_try_advisory_xact_lock($1)"))
                .isTrue();
        assertThat(LockingStrategiesLabServiceImpl.isLabStatement("SELECT 1")).isFalse();
        assertThat(LockingStrategiesLabServiceImpl.isLabStatement(null)).isFalse();
    }

    @Test
    @Timeout(5)
    void sqlStateWalksTheCauseChain() {
        assertThat(LockingStrategiesLabServiceImpl.sqlState(new SQLException("lock", "55P03")))
                .isEqualTo("55P03");
        assertThat(LockingStrategiesLabServiceImpl.sqlState(new SQLException("serialize", "40001")))
                .isEqualTo("40001");
        assertThat(LockingStrategiesLabServiceImpl.sqlState(
                        new RuntimeException("wrapped", new SQLException("lock", "55P03"))))
                .isEqualTo("55P03");
        assertThat(LockingStrategiesLabServiceImpl.sqlState(
                        new IllegalStateException(new RuntimeException(new SQLException("x", "40001")))))
                .isEqualTo("40001");
        assertThat(LockingStrategiesLabServiceImpl.sqlState(new SQLException("blank", " ")))
                .isEqualTo("none");
        assertThat(LockingStrategiesLabServiceImpl.sqlState(new RuntimeException("no sql")))
                .isEqualTo("none");
    }

    @Test
    @Timeout(20)
    void noLockReportsTheLostUpdate() {
        List<Step> steps = List.of(
                new Step(
                        "A",
                        "A reads stock 10",
                        Map.of("sql", LockingStrategiesLabServiceImpl.SELECT_STOCK, "stock", 10)),
                new Step(
                        "B",
                        "B reads stock 10",
                        Map.of("sql", LockingStrategiesLabServiceImpl.SELECT_STOCK, "stock", 10)),
                new Step(
                        "A",
                        "A writes stock 7 and commits",
                        Map.of("sql", LockingStrategiesLabServiceImpl.UPDATE_STOCK, "stock", 7)),
                new Step(
                        "B",
                        "B writes stock 6 and commits",
                        Map.of(
                                "sql",
                                LockingStrategiesLabServiceImpl.UPDATE_STOCK,
                                "stock",
                                6,
                                "rowsUpdated",
                                1,
                                "outcome",
                                COMMITTED)));
        Fixture fixture = new Fixture(
                LockingStrategiesExperiment.NO_LOCK, 6, new Observation(COMMITTED, NO_SQLSTATE, 0, 1, steps));

        LockingStrategiesLabResult result = fixture.run(LockingStrategiesExperiment.NO_LOCK);

        assertThat(result.experiment()).isEqualTo("no-lock");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("final stock", "Integer", "6", "6", true),
                        new Calculation("B outcome", "String", "committed", "committed", true),
                        new Calculation("B SQLSTATE", "String", "none", "none", true),
                        new Calculation("lost update", "Boolean", "true", "true", true),
                        new Calculation("B retries", "Integer", "0", "0", true),
                        new Calculation("rows updated by B", "Integer", "1", "1", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(6);
        for (int i = 0; i < 4; i++) {
            assertNote(events.get(i), "noLock", TraceStatus.SUCCESS);
            assertThat(events.get(i).data()).containsEntry("lockingStrategiesStep", i == 0 || i == 2 ? "A" : "B");
        }
        assertThat(events.get(3).data())
                .containsOnlyKeys("lockingStrategiesStep", "sql", "stock", "rowsUpdated", "outcome")
                .containsEntry("rowsUpdated", 1);
        TraceEvent cleanup = events.get(4);
        assertNote(cleanup, "noLock", TraceStatus.SUCCESS);
        assertThat(cleanup.title()).isEqualTo("Cleanup deleted this run id rows: 0 rows left");
        assertThat(cleanup.data())
                .containsOnlyKeys("lockingStrategiesStep", "rowsLeftAfterCleanup")
                .containsEntry("lockingStrategiesStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);
        TraceEvent checked = events.get(5);
        assertNote(checked, "noLock", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 locking strategy facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(7).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void pessimisticNowaitReportsSqlState55P03() {
        List<Step> steps = List.of(
                new Step(
                        "A",
                        "A locks the row with SELECT ... FOR UPDATE and reads stock 10",
                        Map.of("sql", LockingStrategiesLabServiceImpl.SELECT_FOR_UPDATE, "stock", 10)),
                new Step(
                        "B",
                        "B runs SELECT ... FOR UPDATE NOWAIT and fails with SQLSTATE 55P03, then rolls back",
                        Map.of(
                                "sql",
                                LockingStrategiesLabServiceImpl.SELECT_FOR_UPDATE_NOWAIT,
                                "sqlState",
                                "55P03",
                                "outcome",
                                REJECTED)),
                new Step(
                        "A",
                        "A writes stock 7 and commits",
                        Map.of("sql", LockingStrategiesLabServiceImpl.UPDATE_STOCK, "stock", 7)));
        Fixture fixture = new Fixture(
                LockingStrategiesExperiment.PESSIMISTIC_NOWAIT, 7, new Observation(REJECTED, "55P03", 0, 0, steps));

        LockingStrategiesLabResult result = fixture.run(LockingStrategiesExperiment.PESSIMISTIC_NOWAIT);

        assertThat(result.experiment()).isEqualTo("pessimistic-nowait");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("final stock", "Integer", "7", "7", true),
                        new Calculation("B outcome", "String", "rejected", "rejected", true),
                        new Calculation("B SQLSTATE", "String", "55P03", "55P03", true),
                        new Calculation("lost update", "Boolean", "false", "false", true),
                        new Calculation("B retries", "Integer", "0", "0", true),
                        new Calculation("rows updated by B", "Integer", "0", "0", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(5);
        assertNote(events.get(0), "pessimisticNowait", TraceStatus.SUCCESS);
        assertNote(events.get(2), "pessimisticNowait", TraceStatus.SUCCESS);
        assertNote(events.get(4), "pessimisticNowait", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void optimisticRetryReportsOneRetry() {
        List<Step> steps = List.of(
                new Step("A", "A reads stock 10 version 0", Map.of("stock", 10, "version", 0)),
                new Step("B", "B reads stock 10 version 0", Map.of("stock", 10, "version", 0)),
                new Step("A", "A writes stock 7 version 1 and commits", Map.of("rowsUpdated", 1, "stock", 7)),
                new Step("B", "B stale UPDATE rejected", Map.of("rowsUpdated", 0, "outcome", REJECTED)),
                new Step("B", "B re-reads stock 7 version 1", Map.of("stock", 7, "version", 1)),
                new Step("B", "B retries and commits stock 3 version 2", Map.of("rowsUpdated", 1, "retries", 1)));
        Fixture fixture = new Fixture(
                LockingStrategiesExperiment.OPTIMISTIC_RETRY, 3, new Observation(COMMITTED, NO_SQLSTATE, 1, 1, steps));

        LockingStrategiesLabResult result = fixture.run(LockingStrategiesExperiment.OPTIMISTIC_RETRY);

        assertThat(result.experiment()).isEqualTo("optimistic-retry");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("final stock", "Integer", "3", "3", true),
                        new Calculation("B outcome", "String", "committed", "committed", true),
                        new Calculation("B SQLSTATE", "String", "none", "none", true),
                        new Calculation("lost update", "Boolean", "false", "false", true),
                        new Calculation("B retries", "Integer", "1", "1", true),
                        new Calculation("rows updated by B", "Integer", "1", "1", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        assertNote(fixture.recordedEvents(8).get(7), "optimisticRetry", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Fixture fixture = new Fixture(
                LockingStrategiesExperiment.NO_LOCK,
                6,
                new Observation(REJECTED, NO_SQLSTATE, 0, 0, List.of(new Step("A", "A failed", Map.of()))));

        LockingStrategiesLabResult result = fixture.run(LockingStrategiesExperiment.NO_LOCK);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("final stock", "Integer", "6", "6", true),
                        new Calculation("B outcome", "String", "rejected", "committed", false),
                        new Calculation("B SQLSTATE", "String", "none", "none", true),
                        new Calculation("lost update", "Boolean", "false", "true", false),
                        new Calculation("B retries", "Integer", "0", "0", true),
                        new Calculation("rows updated by B", "Integer", "0", "1", false),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent checked = events.get(2);
        assertNote(checked, "noLock", TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 7 locking strategy facts; 3 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void compareRunsEveryStrategyThroughTheSamePathAndReportsTwoRowsEach() {
        when(jdbcTemplate.queryForObject(
                        eq(LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(), any(), any()))
                .thenReturn(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L);
        when(jdbcTemplate.queryForObject(
                        eq(LockingStrategiesLabServiceImpl.SELECT_FINAL_STOCK), eq(Integer.class), any()))
                .thenReturn(6, 3, 7, 3, 7, 7, 7, 7);
        when(jdbcTemplate.queryForObject(eq(LockingStrategiesLabServiceImpl.COUNT_RUN), eq(Long.class), any()))
                .thenReturn(0L);
        List<UUID> runIds = new ArrayList<>();
        LockingStrategiesLabServiceImpl.ExperimentRunner runner = (experiment, runId, id) -> {
            runIds.add(runId);
            return new Observation(
                    LockingStrategiesLabServiceImpl.expectedBOutcome(experiment),
                    LockingStrategiesLabServiceImpl.expectedBSqlState(experiment),
                    LockingStrategiesLabServiceImpl.expectedBRetries(experiment),
                    LockingStrategiesLabServiceImpl.expectedBRowsUpdated(experiment),
                    List.of(new Step("A", experiment.slug() + " step", Map.of())));
        };
        LockingStrategiesLabServiceImpl service = new LockingStrategiesLabServiceImpl(jdbcTemplate, recorder, runner);

        LockingStrategiesLabResult result = service.run(LockingStrategiesExperiment.COMPARE);

        assertThat(result.experiment()).isEqualTo("compare");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("no-lock final stock", "Integer", "6", "6", true),
                        new Calculation("no-lock B outcome", "String", "committed", "committed", true),
                        new Calculation("atomic-update final stock", "Integer", "3", "3", true),
                        new Calculation("atomic-update B outcome", "String", "committed", "committed", true),
                        new Calculation("optimistic-version final stock", "Integer", "7", "7", true),
                        new Calculation("optimistic-version B outcome", "String", "rejected", "rejected", true),
                        new Calculation("optimistic-retry final stock", "Integer", "3", "3", true),
                        new Calculation("optimistic-retry B outcome", "String", "committed", "committed", true),
                        new Calculation("pessimistic-nowait final stock", "Integer", "7", "7", true),
                        new Calculation("pessimistic-nowait B outcome", "String", "rejected", "rejected", true),
                        new Calculation("repeatable-read final stock", "Integer", "7", "7", true),
                        new Calculation("repeatable-read B outcome", "String", "rejected", "rejected", true),
                        new Calculation("serializable final stock", "Integer", "7", "7", true),
                        new Calculation("serializable B outcome", "String", "rejected", "rejected", true),
                        new Calculation("advisory-lock final stock", "Integer", "7", "7", true),
                        new Calculation("advisory-lock B outcome", "String", "rejected", "rejected", true));
        assertThat(runIds).hasSize(8).doesNotHaveDuplicates();
        List<TraceEvent> events = recordedEvents(8 * 3 + 1);
        for (int i = 0; i < 8; i++) {
            String methodName =
                    LockingStrategiesLabServiceImpl.methodName(LockingStrategiesLabServiceImpl.STRATEGIES.get(i));
            assertNote(events.get(i * 3), methodName, TraceStatus.SUCCESS);
            assertNote(events.get(i * 3 + 1), methodName, TraceStatus.SUCCESS);
            assertNote(events.get(i * 3 + 2), methodName, TraceStatus.SUCCESS);
            assertThat(calculationRows(events.get(i * 3 + 2))).hasSize(7);
        }
        TraceEvent comparison = events.get(24);
        assertNote(comparison, "compare", TraceStatus.SUCCESS);
        assertThat(comparison.title())
                .isEqualTo("Checked 16 locking strategy facts; 0 differ from the observed results");
        assertThat(calculationRows(comparison))
                .hasSize(16)
                .allSatisfy(row -> assertThat(row).containsEntry("exact", true));
        verify(jdbcTemplate, times(8))
                .queryForObject(
                        eq(LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(), any(), any());
        verify(jdbcTemplate, times(8))
                .update(eq(LockingStrategiesLabServiceImpl.DELETE_RUN), ArgumentMatchers.<Object>any());
        verify(jdbcTemplate, times(8))
                .queryForObject(eq(LockingStrategiesLabServiceImpl.COUNT_RUN), eq(Long.class), any());
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        AtomicReference<Long> seededId = new AtomicReference<>();
        LockingStrategiesLabServiceImpl.ExperimentRunner failing = (experiment, id, rowId) -> {
            runId.set(id);
            seededId.set(rowId);
            throw new IllegalStateException("runner failed");
        };
        LockingStrategiesLabServiceImpl service = new LockingStrategiesLabServiceImpl(jdbcTemplate, recorder, failing);
        when(jdbcTemplate.queryForObject(
                        eq(LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(), any(), any()))
                .thenReturn(11L);

        assertThatThrownBy(() -> service.run(LockingStrategiesExperiment.SERIALIZABLE))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        assertThat(seededId.get()).isEqualTo(11L);
        verify(jdbcTemplate)
                .queryForObject(
                        LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID,
                        Long.class,
                        runId.get(),
                        LockingStrategiesLabServiceImpl.PRODUCT,
                        LockingStrategiesLabServiceImpl.INITIAL_STOCK);
        verify(jdbcTemplate).update(LockingStrategiesLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never())
                .queryForObject(eq(LockingStrategiesLabServiceImpl.COUNT_RUN), eq(Long.class), any());
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(LockingStrategiesLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.title()).isNotBlank();
        assertThat(event.explanation()).isNotBlank();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private List<TraceEvent> recordedEvents(int expectedEvents) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(expectedEvents)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }

    /** Mocked JdbcTemplate and TraceRecorder plus a stub runner for one service call. */
    private final class Fixture {

        private final LockingStrategiesExperiment experiment;
        private final int finalStock;
        private final Observation observation;
        private UUID runId;

        private Fixture(LockingStrategiesExperiment experiment, int finalStock, Observation observation) {
            this.experiment = experiment;
            this.finalStock = finalStock;
            this.observation = observation;
            when(jdbcTemplate.queryForObject(
                            eq(LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID),
                            eq(Long.class),
                            any(),
                            any(),
                            any()))
                    .thenReturn(1L);
            when(jdbcTemplate.queryForObject(
                            eq(LockingStrategiesLabServiceImpl.SELECT_FINAL_STOCK), eq(Integer.class), any()))
                    .thenReturn(finalStock);
            when(jdbcTemplate.queryForObject(eq(LockingStrategiesLabServiceImpl.COUNT_RUN), eq(Long.class), any()))
                    .thenReturn(0L);
        }

        private LockingStrategiesLabResult run(LockingStrategiesExperiment requested) {
            LockingStrategiesLabServiceImpl service =
                    new LockingStrategiesLabServiceImpl(jdbcTemplate, recorder, (exp, id, rowId) -> {
                        assertThat(exp).isEqualTo(experiment);
                        assertThat(rowId).isEqualTo(1L);
                        this.runId = id;
                        return observation;
                    });
            return service.run(requested);
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            return LockingStrategiesLabServiceImplTest.this.recordedEvents(expectedEvents);
        }

        private void assertSeedAndCleanup() {
            InOrder order = inOrder(jdbcTemplate);
            order.verify(jdbcTemplate)
                    .queryForObject(
                            LockingStrategiesLabServiceImpl.INSERT_RETURNING_ID,
                            Long.class,
                            runId,
                            LockingStrategiesLabServiceImpl.PRODUCT,
                            LockingStrategiesLabServiceImpl.INITIAL_STOCK);
            order.verify(jdbcTemplate)
                    .queryForObject(LockingStrategiesLabServiceImpl.SELECT_FINAL_STOCK, Integer.class, 1L);
            order.verify(jdbcTemplate).update(LockingStrategiesLabServiceImpl.DELETE_RUN, runId);
            order.verify(jdbcTemplate).queryForObject(LockingStrategiesLabServiceImpl.COUNT_RUN, Long.class, runId);
        }
    }
}
