package com.javadeeplab.database.deadlock.service.impl;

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

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.deadlock.dto.DeadlockLabResult;
import com.javadeeplab.database.deadlock.dto.DeadlockLabResult.Calculation;
import com.javadeeplab.database.deadlock.model.DeadlockExperiment;
import com.javadeeplab.database.deadlock.service.impl.DeadlockLabServiceImpl.Observation;
import com.javadeeplab.database.deadlock.service.impl.DeadlockLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class DeadlockLabServiceImplTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> DeadlockExperiment.fromSlug("dead-lock"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Deadlock experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(DeadlockExperiment.values())
                .extracting(DeadlockExperiment::slug)
                .containsExactly("deadlock", "consistent-order", "blocking-view");
        assertThat(DeadlockExperiment.values())
                .extracting(DeadlockLabServiceImpl::methodName)
                .containsExactly("deadlock", "consistentOrder", "blockingView");
        for (DeadlockExperiment experiment : DeadlockExperiment.values()) {
            assertThat(DeadlockExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedValuesAreHardCodedPerExperiment() {
        assertThat(DeadlockLabServiceImpl.expectedFinalBalanceSum(DeadlockExperiment.DEADLOCK))
                .isEqualTo(180);
        assertThat(DeadlockLabServiceImpl.expectedFinalBalanceSum(DeadlockExperiment.CONSISTENT_ORDER))
                .isEqualTo(160);
        assertThat(DeadlockLabServiceImpl.expectedFinalBalanceSum(DeadlockExperiment.BLOCKING_VIEW))
                .isEqualTo(200);
        assertThat(DeadlockLabServiceImpl.expectedDeadlocks(DeadlockExperiment.DEADLOCK))
                .isEqualTo(1);
        assertThat(DeadlockLabServiceImpl.expectedDeadlocks(DeadlockExperiment.CONSISTENT_ORDER))
                .isZero();
        assertThat(DeadlockLabServiceImpl.expectedDeadlocks(DeadlockExperiment.BLOCKING_VIEW))
                .isZero();
        assertThat(DeadlockLabServiceImpl.expectedCommitted(DeadlockExperiment.DEADLOCK))
                .isEqualTo(1);
        assertThat(DeadlockLabServiceImpl.expectedCommitted(DeadlockExperiment.CONSISTENT_ORDER))
                .isEqualTo(2);
        assertThat(DeadlockLabServiceImpl.expectedCommitted(DeadlockExperiment.BLOCKING_VIEW))
                .isZero();
        assertThat(DeadlockLabServiceImpl.expectedRolledBack(DeadlockExperiment.DEADLOCK))
                .isEqualTo(1);
        assertThat(DeadlockLabServiceImpl.expectedRolledBack(DeadlockExperiment.CONSISTENT_ORDER))
                .isZero();
        assertThat(DeadlockLabServiceImpl.expectedRolledBack(DeadlockExperiment.BLOCKING_VIEW))
                .isEqualTo(2);
        assertThat(DeadlockLabServiceImpl.victimIsAOrB("A")).isTrue();
        assertThat(DeadlockLabServiceImpl.victimIsAOrB("B")).isTrue();
        assertThat(DeadlockLabServiceImpl.victimIsAOrB("none")).isFalse();
        assertThat(DeadlockLabServiceImpl.victimIsAOrB("AB")).isFalse();
    }

    @Test
    @Timeout(5)
    void sqlHelpersRecogniseLabStatements() {
        assertThat(DeadlockLabServiceImpl.normalizeSql("  UPDATE lab_dl_account\n SET balance = balance - ? "))
                .isEqualTo("update lab_dl_account set balance = balance - ?");
        assertThat(DeadlockLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(DeadlockLabServiceImpl.isLabStatement(DeadlockLabServiceImpl.UPDATE_BALANCE))
                .isTrue();
        assertThat(DeadlockLabServiceImpl.isLabStatement(DeadlockLabServiceImpl.INSERT_ACCOUNT))
                .isTrue();
        assertThat(DeadlockLabServiceImpl.isLabStatement("SELECT pg_backend_pid()"))
                .isFalse();
        assertThat(DeadlockLabServiceImpl.isLabStatement("SELECT count(*) FROM pg_locks WHERE pid = ? AND NOT granted"))
                .isFalse();
        assertThat(DeadlockLabServiceImpl.isLabStatement(null)).isFalse();
    }

    @Test
    @Timeout(5)
    void sqlStateWalksTheCauseChain() {
        assertThat(DeadlockLabServiceImpl.sqlState(new SQLException("deadlock", "40P01")))
                .isEqualTo("40P01");
        assertThat(DeadlockLabServiceImpl.sqlState(
                        new RuntimeException("wrapped", new SQLException("deadlock", "40P01"))))
                .isEqualTo("40P01");
        assertThat(DeadlockLabServiceImpl.sqlState(
                        new IllegalStateException(new RuntimeException(new SQLException("x", "55P03")))))
                .isEqualTo("55P03");
        assertThat(DeadlockLabServiceImpl.sqlState(new SQLException("blank", " ")))
                .isEqualTo("none");
        assertThat(DeadlockLabServiceImpl.sqlState(new RuntimeException("no sql")))
                .isEqualTo("none");
        assertThat(DeadlockLabServiceImpl.sqlState(null)).isEqualTo("none");
    }

    @Test
    @Timeout(20)
    void deadlockReportsTheVictimAsAnInformationalRow() {
        List<Step> steps = List.of(
                new Step("A", "A updates account-1 and holds the row lock", Map.of("sql", "_", "pid", 10)),
                new Step("B", "B updates account-2 and holds the row lock", Map.of("sql", "_", "pid", 11)),
                new Step("A", "A tries to update account-2 and waits", Map.of("pid", 10, "waited", true)),
                new Step("B", "B tries to update account-1 while holding account-2", Map.of("pid", 11, "waited", true)),
                new Step("A", "PostgreSQL aborts A with SQLSTATE 40P01", Map.of("victim", "A")));
        Observation observation = new Observation(1, 1, 1, "A", true, 1, "transactionid", "ShareLock", true, steps);
        Fixture fixture = new Fixture(DeadlockExperiment.DEADLOCK, 180, observation);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.DEADLOCK);

        assertThat(result.experiment()).isEqualTo("deadlock");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("deadlocks detected (40P01)", "Integer", "1", "1", true),
                        new Calculation("transactions committed", "Integer", "1", "1", true),
                        new Calculation("transactions rolled back", "Integer", "1", "1", true),
                        new Calculation("victim", "String", "A", "A or B", true),
                        new Calculation("final balance sum", "Integer", "180", "180", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(7);
        for (int i = 0; i < 5; i++) {
            assertNote(events.get(i), "deadlock", TraceStatus.SUCCESS);
            assertThat(events.get(i).data()).containsKey("deadlockStep");
        }
        TraceEvent cleanup = events.get(5);
        assertNote(cleanup, "deadlock", TraceStatus.SUCCESS);
        assertThat(cleanup.title()).isEqualTo("Cleanup deleted this run id rows: 0 rows left");
        assertThat(cleanup.data())
                .containsOnlyKeys("deadlockStep", "rowsLeftAfterCleanup")
                .containsEntry("deadlockStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);
        TraceEvent checked = events.get(6);
        assertNote(checked, "deadlock", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 6 deadlock facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(6).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void deadlockVictimCanBeBAndAnUnknownVictimIsNotExact() {
        Observation bVictim = new Observation(
                1,
                1,
                1,
                "B",
                true,
                1,
                "transactionid",
                "ShareLock",
                true,
                List.of(new Step("B", "B aborted", Map.of())));
        Fixture fixture = new Fixture(DeadlockExperiment.DEADLOCK, 180, bVictim);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.DEADLOCK);

        assertThat(result.calculations().get(3)).isEqualTo(new Calculation("victim", "String", "B", "A or B", true));
    }

    @Test
    @Timeout(20)
    void anUnknownDeadlockVictimIsNotExact() {
        Observation noVictim = new Observation(1, 1, 1, "none", true, 1, "none", "none", false, List.of());
        Fixture fixture = new Fixture(DeadlockExperiment.DEADLOCK, 180, noVictim);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.DEADLOCK);

        assertThat(result.calculations().get(3))
                .isEqualTo(new Calculation("victim", "String", "none", "A or B", false));
        List<TraceEvent> events = fixture.recordedEvents(2);
        assertThat(events.get(1).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(1).title()).isEqualTo("Checked 6 deadlock facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void consistentOrderReportsNoDeadlockAndTwoCommits() {
        List<Step> steps = List.of(
                new Step("A", "A locks account-1", Map.of("sql", "_", "pid", 10)),
                new Step("B", "B waits on account-1", Map.of("pid", 11, "waited", true)),
                new Step("A", "A updates account-2 and commits", Map.of("sql", "_", "pid", 10)),
                new Step("B", "B updates account-2 and commits", Map.of("sql", "_", "pid", 11)));
        Observation observation = new Observation(0, 2, 0, "none", true, 1, "transactionid", "ShareLock", true, steps);
        Fixture fixture = new Fixture(DeadlockExperiment.CONSISTENT_ORDER, 160, observation);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.CONSISTENT_ORDER);

        assertThat(result.experiment()).isEqualTo("consistent-order");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("deadlocks detected (40P01)", "Integer", "0", "0", true),
                        new Calculation("transactions committed", "Integer", "2", "2", true),
                        new Calculation("B waited for A", "Boolean", "true", "true", true),
                        new Calculation("final balance sum", "Integer", "160", "160", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(6);
        assertNote(events.get(5), "consistentOrder", TraceStatus.SUCCESS);
        assertThat(events.get(5).title()).isEqualTo("Checked 5 deadlock facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void blockingViewReportsTheWaitingLockAndBlockingPids() {
        List<Step> steps = List.of(
                new Step("A", "A locks account-1", Map.of("sql", "_", "pid", 10)),
                new Step("B", "B waits on account-1", Map.of("pid", 11, "waited", true)),
                new Step("observer", "Observer reads pg_locks", Map.of("blockingPids", List.of(10))),
                new Step("A", "A rolls back", Map.of("outcome", "rolled back")));
        Observation observation = new Observation(0, 0, 2, "none", true, 1, "transactionid", "ShareLock", true, steps);
        Fixture fixture = new Fixture(DeadlockExperiment.BLOCKING_VIEW, 200, observation);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.BLOCKING_VIEW);

        assertThat(result.experiment()).isEqualTo("blocking-view");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B waiting locks (granted = false)", "Integer", "1", "1", true),
                        new Calculation("B waiting lock type", "String", "transactionid", "transactionid", true),
                        new Calculation("pg_blocking_pids(B) contains A pid", "Boolean", "true", "true", true),
                        new Calculation("final balance sum", "Integer", "200", "200", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(6);
        assertNote(events.get(2), "blockingView", TraceStatus.SUCCESS);
        assertThat(events.get(2).data()).containsEntry("deadlockStep", "observer");
        assertNote(events.get(5), "blockingView", TraceStatus.SUCCESS);
        assertThat(events.get(5).title()).isEqualTo("Checked 5 deadlock facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Observation observation = new Observation(
                0, 2, 0, "none", false, 1, "tuple", "ExclusiveLock", false, List.of(new Step("A", "A", Map.of())));
        Fixture fixture = new Fixture(DeadlockExperiment.BLOCKING_VIEW, 190, observation);

        DeadlockLabResult result = fixture.run(DeadlockExperiment.BLOCKING_VIEW);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B waiting locks (granted = false)", "Integer", "1", "1", true),
                        new Calculation("B waiting lock type", "String", "tuple", "transactionid", false),
                        new Calculation("pg_blocking_pids(B) contains A pid", "Boolean", "false", "true", false),
                        new Calculation("final balance sum", "Integer", "190", "200", false),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent checked = events.get(2);
        assertNote(checked, "blockingView", TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 5 deadlock facts; 3 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        AtomicReference<long[]> rowIds = new AtomicReference<>();
        DeadlockLabServiceImpl.ExperimentRunner failing = (experiment, id, row1, row2) -> {
            runId.set(id);
            rowIds.set(new long[] {row1, row2});
            throw new IllegalStateException("runner failed");
        };
        DeadlockLabServiceImpl service = new DeadlockLabServiceImpl(jdbcTemplate, recorder, failing);
        when(jdbcTemplate.queryForObject(
                        eq(DeadlockLabServiceImpl.INSERT_ACCOUNT), eq(Long.class), any(), any(), any()))
                .thenReturn(11L, 12L);

        assertThatThrownBy(() -> service.run(DeadlockExperiment.DEADLOCK))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        assertThat(rowIds.get()).containsExactly(11L, 12L);
        InOrder order = inOrder(jdbcTemplate);
        order.verify(jdbcTemplate)
                .queryForObject(
                        DeadlockLabServiceImpl.INSERT_ACCOUNT,
                        Long.class,
                        runId.get(),
                        DeadlockLabServiceImpl.ACCOUNT_1,
                        DeadlockLabServiceImpl.INITIAL_BALANCE);
        order.verify(jdbcTemplate)
                .queryForObject(
                        DeadlockLabServiceImpl.INSERT_ACCOUNT,
                        Long.class,
                        runId.get(),
                        DeadlockLabServiceImpl.ACCOUNT_2,
                        DeadlockLabServiceImpl.INITIAL_BALANCE);
        order.verify(jdbcTemplate).update(DeadlockLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never()).queryForObject(eq(DeadlockLabServiceImpl.COUNT_RUN), eq(Long.class), any());
        verify(jdbcTemplate, never())
                .queryForObject(eq(DeadlockLabServiceImpl.SELECT_BALANCE_SUM), eq(Long.class), any());
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(DeadlockLabServiceImpl.class.getName());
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

        private final DeadlockExperiment experiment;
        private final int finalBalanceSum;
        private final Observation observation;
        private UUID runId;

        private Fixture(DeadlockExperiment experiment, int finalBalanceSum, Observation observation) {
            this.experiment = experiment;
            this.finalBalanceSum = finalBalanceSum;
            this.observation = observation;
            when(jdbcTemplate.queryForObject(
                            eq(DeadlockLabServiceImpl.INSERT_ACCOUNT), eq(Long.class), any(), any(), any()))
                    .thenReturn(1L, 2L);
            when(jdbcTemplate.queryForObject(eq(DeadlockLabServiceImpl.SELECT_BALANCE_SUM), eq(Long.class), any()))
                    .thenReturn((long) finalBalanceSum);
            when(jdbcTemplate.queryForObject(eq(DeadlockLabServiceImpl.COUNT_RUN), eq(Long.class), any()))
                    .thenReturn(0L);
        }

        private DeadlockLabResult run(DeadlockExperiment requested) {
            DeadlockLabServiceImpl service =
                    new DeadlockLabServiceImpl(jdbcTemplate, recorder, (exp, id, row1, row2) -> {
                        assertThat(exp).isEqualTo(experiment);
                        assertThat(row1).isEqualTo(1L);
                        assertThat(row2).isEqualTo(2L);
                        this.runId = id;
                        return observation;
                    });
            return service.run(requested);
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            return DeadlockLabServiceImplTest.this.recordedEvents(expectedEvents);
        }

        private void assertSeedAndCleanup() {
            InOrder order = inOrder(jdbcTemplate);
            order.verify(jdbcTemplate)
                    .queryForObject(
                            DeadlockLabServiceImpl.INSERT_ACCOUNT,
                            Long.class,
                            runId,
                            DeadlockLabServiceImpl.ACCOUNT_1,
                            DeadlockLabServiceImpl.INITIAL_BALANCE);
            order.verify(jdbcTemplate)
                    .queryForObject(
                            DeadlockLabServiceImpl.INSERT_ACCOUNT,
                            Long.class,
                            runId,
                            DeadlockLabServiceImpl.ACCOUNT_2,
                            DeadlockLabServiceImpl.INITIAL_BALANCE);
            order.verify(jdbcTemplate).queryForObject(DeadlockLabServiceImpl.SELECT_BALANCE_SUM, Long.class, runId);
            order.verify(jdbcTemplate).update(DeadlockLabServiceImpl.DELETE_RUN, runId);
            order.verify(jdbcTemplate).queryForObject(DeadlockLabServiceImpl.COUNT_RUN, Long.class, runId);
        }
    }
}
