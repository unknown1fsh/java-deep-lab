package com.javadeeplab.database.pessimistic.service.impl;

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

import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult;
import com.javadeeplab.database.pessimistic.dto.PessimisticLockingLabResult.Calculation;
import com.javadeeplab.database.pessimistic.model.PessimisticLockingExperiment;
import com.javadeeplab.database.pessimistic.service.impl.PessimisticLockingLabServiceImpl.Observation;
import com.javadeeplab.database.pessimistic.service.impl.PessimisticLockingLabServiceImpl.Seed;
import com.javadeeplab.database.pessimistic.service.impl.PessimisticLockingLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class PessimisticLockingLabServiceImplTest {

    private static final String LOCK_EXCEPTION = PessimisticLockingLabServiceImpl.LOCK_EXCEPTION;
    private static final String SELECT_NOWAIT =
            "select j1_0.id,j1_0.name,j1_0.run_id,j1_0.status from lab_lk_job j1_0 where j1_0.id=? for update nowait";
    private static final String SELECT_SKIP_LOCKED =
            "select j1_0.id,j1_0.name,j1_0.run_id,j1_0.status from lab_lk_job j1_0 "
                    + "where j1_0.run_id=? order by j1_0.id fetch first ? rows only for update skip locked";
    private static final String SELECT_PLAIN =
            "select j1_0.id,j1_0.name,j1_0.run_id,j1_0.status from lab_lk_job j1_0 where j1_0.id=? for update";
    private static final String SELECT_SHARE_NOWAIT =
            "select j1_0.id,j1_0.name,j1_0.run_id,j1_0.status from lab_lk_job j1_0 where j1_0.id=? for share nowait";

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> PessimisticLockingExperiment.fromSlug("optimistic-locking"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Pessimistic locking experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(PessimisticLockingExperiment.values())
                .extracting(PessimisticLockingExperiment::slug)
                .containsExactly("lock-timeout", "nowait", "skip-locked", "shared-read", "after-commit");
        assertThat(PessimisticLockingExperiment.values())
                .extracting(PessimisticLockingLabServiceImpl::methodName)
                .containsExactly("lockTimeout", "nowait", "skipLocked", "sharedRead", "afterCommit");
        for (PessimisticLockingExperiment experiment : PessimisticLockingExperiment.values()) {
            assertThat(PessimisticLockingExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void expectedValuesAreHardCodedPerExperiment() {
        for (PessimisticLockingExperiment experiment : PessimisticLockingExperiment.values()) {
            String expectedLockModes = experiment == PessimisticLockingExperiment.SHARED_READ
                    ? "PESSIMISTIC_READ,PESSIMISTIC_WRITE"
                    : "PESSIMISTIC_WRITE";
            assertThat(PessimisticLockingLabServiceImpl.expectedBLockModes(experiment))
                    .isEqualTo(expectedLockModes);
        }

        assertThat(PessimisticLockingLabServiceImpl.expectedContainsNowait(PessimisticLockingExperiment.LOCK_TIMEOUT))
                .isFalse();
        assertThat(PessimisticLockingLabServiceImpl.expectedContainsNowait(PessimisticLockingExperiment.NOWAIT))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.expectedContainsNowait(PessimisticLockingExperiment.SKIP_LOCKED))
                .isFalse();
        assertThat(PessimisticLockingLabServiceImpl.expectedContainsNowait(PessimisticLockingExperiment.SHARED_READ))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.expectedContainsNowait(PessimisticLockingExperiment.AFTER_COMMIT))
                .isTrue();

        for (PessimisticLockingExperiment experiment : PessimisticLockingExperiment.values()) {
            assertThat(PessimisticLockingLabServiceImpl.expectedContainsSkipLocked(experiment))
                    .isEqualTo(experiment == PessimisticLockingExperiment.SKIP_LOCKED);
        }

        assertThat(PessimisticLockingLabServiceImpl.expectedBException(PessimisticLockingExperiment.LOCK_TIMEOUT))
                .isEqualTo(LOCK_EXCEPTION);
        assertThat(PessimisticLockingLabServiceImpl.expectedBException(PessimisticLockingExperiment.NOWAIT))
                .isEqualTo(LOCK_EXCEPTION);
        assertThat(PessimisticLockingLabServiceImpl.expectedBException(PessimisticLockingExperiment.SKIP_LOCKED))
                .isEqualTo(PessimisticLockingLabServiceImpl.NO_EXCEPTION);
        assertThat(PessimisticLockingLabServiceImpl.expectedBException(PessimisticLockingExperiment.SHARED_READ))
                .isEqualTo(LOCK_EXCEPTION);
        assertThat(PessimisticLockingLabServiceImpl.expectedBException(PessimisticLockingExperiment.AFTER_COMMIT))
                .isEqualTo(PessimisticLockingLabServiceImpl.NO_EXCEPTION);

        assertThat(PessimisticLockingLabServiceImpl.expectedSqlState(PessimisticLockingExperiment.LOCK_TIMEOUT))
                .isEqualTo("55P03");
        assertThat(PessimisticLockingLabServiceImpl.expectedSqlState(PessimisticLockingExperiment.NOWAIT))
                .isEqualTo("55P03");
        assertThat(PessimisticLockingLabServiceImpl.expectedSqlState(PessimisticLockingExperiment.SKIP_LOCKED))
                .isEqualTo("none");
        assertThat(PessimisticLockingLabServiceImpl.expectedSqlState(PessimisticLockingExperiment.SHARED_READ))
                .isEqualTo("55P03");
        assertThat(PessimisticLockingLabServiceImpl.expectedSqlState(PessimisticLockingExperiment.AFTER_COMMIT))
                .isEqualTo("none");

        assertThat(PessimisticLockingLabServiceImpl.expectedJobsBGot(PessimisticLockingExperiment.LOCK_TIMEOUT))
                .isEqualTo("none");
        assertThat(PessimisticLockingLabServiceImpl.expectedJobsBGot(PessimisticLockingExperiment.NOWAIT))
                .isEqualTo("none");
        assertThat(PessimisticLockingLabServiceImpl.expectedJobsBGot(PessimisticLockingExperiment.SKIP_LOCKED))
                .isEqualTo("job-3,job-4,job-5");
        assertThat(PessimisticLockingLabServiceImpl.expectedJobsBGot(PessimisticLockingExperiment.SHARED_READ))
                .isEqualTo("job-1");
        assertThat(PessimisticLockingLabServiceImpl.expectedJobsBGot(PessimisticLockingExperiment.AFTER_COMMIT))
                .isEqualTo("job-1");

        for (PessimisticLockingExperiment experiment : PessimisticLockingExperiment.values()) {
            assertThat(PessimisticLockingLabServiceImpl.expectedWaitedAtLeast150Ms(experiment))
                    .isEqualTo(experiment == PessimisticLockingExperiment.LOCK_TIMEOUT);
        }
    }

    @Test
    @Timeout(5)
    void sqlNormalizationDetectsNowaitAndSkipLockedRegardlessOfCaseAndWhitespace() {
        assertThat(PessimisticLockingLabServiceImpl.normalizeSql("  SELECT *\n FROM lab_lk_job\t FOR UPDATE "))
                .isEqualTo("select * from lab_lk_job for update");
        assertThat(PessimisticLockingLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(List.of(SELECT_NOWAIT)))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(
                        List.of("SELECT * FROM lab_lk_job FOR UPDATE NOWAIT")))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(List.of(SELECT_PLAIN)))
                .isFalse();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(
                        List.of(SELECT_PLAIN, "SELECT * FROM lab_lk_job FOR SHARE NOWAIT")))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(List.of())).isFalse();
        assertThat(PessimisticLockingLabServiceImpl.containsNowait(null)).isFalse();

        assertThat(PessimisticLockingLabServiceImpl.containsSkipLocked(List.of(SELECT_SKIP_LOCKED)))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.containsSkipLocked(
                        List.of("SELECT * FROM lab_lk_job FOR UPDATE\nSKIP   LOCKED")))
                .isTrue();
        assertThat(PessimisticLockingLabServiceImpl.containsSkipLocked(List.of(SELECT_NOWAIT)))
                .isFalse();
        assertThat(PessimisticLockingLabServiceImpl.containsSkipLocked(List.of()))
                .isFalse();
        assertThat(PessimisticLockingLabServiceImpl.containsSkipLocked(null)).isFalse();

        assertThat(PessimisticLockingLabServiceImpl.jobsList(List.of("job-3", "job-4", "job-5")))
                .isEqualTo("job-3,job-4,job-5");
        assertThat(PessimisticLockingLabServiceImpl.jobsList(List.of())).isEqualTo("none");
        assertThat(PessimisticLockingLabServiceImpl.jobsList(null)).isEqualTo("none");
    }

    @Test
    @Timeout(5)
    void sqlStateWalksTheCauseChain() {
        assertThat(PessimisticLockingLabServiceImpl.sqlState(new SQLException("lock", "55P03")))
                .isEqualTo("55P03");
        assertThat(PessimisticLockingLabServiceImpl.sqlState(
                        new RuntimeException("wrapped", new SQLException("lock", "55P03"))))
                .isEqualTo("55P03");
        assertThat(PessimisticLockingLabServiceImpl.sqlState(
                        new IllegalStateException(new RuntimeException(new SQLException("x", "40001")))))
                .isEqualTo("40001");
        assertThat(PessimisticLockingLabServiceImpl.sqlState(new SQLException("blank", " ")))
                .isEqualTo("none");
        assertThat(PessimisticLockingLabServiceImpl.sqlState(new RuntimeException("no sql")))
                .isEqualTo("none");
    }

    @Test
    @Timeout(20)
    void lockTimeoutWaitsAndFailsWith55P03() {
        Observation observed = new Observation(
                List.of(PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_PLAIN),
                LOCK_EXCEPTION,
                "55P03",
                List.of(),
                true,
                List.of(
                        new Step(
                                "A",
                                "A locks job-1 with FOR UPDATE",
                                Map.of("sql", PessimisticLockingLabServiceImpl.SELECT_FOR_UPDATE)),
                        new Step(
                                "B",
                                "B tries PESSIMISTIC_WRITE on job-1 with lock_timeout 200ms and fails with "
                                        + LOCK_EXCEPTION + " (SQLSTATE 55P03)",
                                Map.of(
                                        "sql",
                                        SELECT_PLAIN,
                                        "exception",
                                        LOCK_EXCEPTION,
                                        "sqlState",
                                        "55P03",
                                        "waitedAtLeast150Ms",
                                        true))));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.LOCK_TIMEOUT);

        assertThat(result.experiment()).isEqualTo("lock-timeout");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE", true),
                        new Calculation("B SQL contains nowait", "Boolean", "false", "false", true),
                        new Calculation("B SQL contains skip locked", "Boolean", "false", "false", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("SQLSTATE", "String", "55P03", "55P03", true),
                        new Calculation("B waited >= 150 ms", "Boolean", "true", "true", true),
                        new Calculation("jobs B got", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(4);
        assertNote(events.get(0), "lockTimeout", TraceStatus.SUCCESS);
        assertThat(events.get(0).title()).isEqualTo("A locks job-1 with FOR UPDATE");
        assertThat(events.get(0).data())
                .containsOnlyKeys("pessimisticStep", "sql")
                .containsEntry("pessimisticStep", "A");
        assertNote(events.get(1), "lockTimeout", TraceStatus.SUCCESS);
        assertThat(events.get(1).data())
                .containsOnlyKeys("pessimisticStep", "sql", "exception", "sqlState", "waitedAtLeast150Ms")
                .containsEntry("pessimisticStep", "B")
                .containsEntry("waitedAtLeast150Ms", true);
        assertNote(events.get(2), "lockTimeout", TraceStatus.SUCCESS);
        assertThat(events.get(2).title()).isEqualTo("Cleanup deleted this run id rows: 0 rows left");
        assertThat(events.get(2).data())
                .containsOnlyKeys("pessimisticStep", "rowsLeftAfterCleanup")
                .containsEntry("pessimisticStep", "cleanup")
                .containsEntry("rowsLeftAfterCleanup", 0);
        TraceEvent checked = events.get(3);
        assertNote(checked, "lockTimeout", TraceStatus.SUCCESS);
        assertThat(checked.title())
                .isEqualTo("Checked 8 pessimistic locking facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(8).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void nowaitFailsImmediatelyWithNowaitSql() {
        Observation observed = new Observation(
                List.of(PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_NOWAIT),
                LOCK_EXCEPTION,
                "55P03",
                List.of(),
                false,
                List.of(new Step("B", "B fails with NOWAIT", Map.of("sql", SELECT_NOWAIT))));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.NOWAIT);

        assertThat(result.experiment()).isEqualTo("nowait");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE", true),
                        new Calculation("B SQL contains nowait", "Boolean", "true", "true", true),
                        new Calculation("B SQL contains skip locked", "Boolean", "false", "false", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("SQLSTATE", "String", "55P03", "55P03", true),
                        new Calculation("jobs B got", "String", "none", "none", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(2), "nowait", TraceStatus.SUCCESS);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 pessimistic locking facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void skipLockedReturnsJob3Job4AndJob5WithSkipLockedSql() {
        Observation observed = new Observation(
                List.of(PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_SKIP_LOCKED),
                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                List.of("job-3", "job-4", "job-5"),
                false,
                List.of(new Step(
                        "B",
                        "B queries up to 3 jobs with PESSIMISTIC_WRITE SKIP LOCKED and gets job-3,job-4,job-5",
                        Map.of("sql", SELECT_SKIP_LOCKED, "jobs", "job-3,job-4,job-5"))));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.SKIP_LOCKED);

        assertThat(result.experiment()).isEqualTo("skip-locked");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE", true),
                        new Calculation("B SQL contains nowait", "Boolean", "false", "false", true),
                        new Calculation("B SQL contains skip locked", "Boolean", "true", "true", true),
                        new Calculation(
                                "B exception",
                                "String",
                                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                                true),
                        new Calculation(
                                "SQLSTATE",
                                "String",
                                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                                true),
                        new Calculation("jobs B got", "String", "job-3,job-4,job-5", "job-3,job-4,job-5", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(0), "skipLocked", TraceStatus.SUCCESS);
        assertThat(events.get(0).title())
                .isEqualTo("B queries up to 3 jobs with PESSIMISTIC_WRITE SKIP LOCKED and gets job-3,job-4,job-5");
        assertThat(events.get(0).data())
                .containsOnlyKeys("pessimisticStep", "sql", "jobs")
                .containsEntry("jobs", "job-3,job-4,job-5");
        assertNote(events.get(2), "skipLocked", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void sharedReadLetsTheReaderThroughAndRejectsTheWriter() {
        Observation observed = new Observation(
                List.of(
                        PessimisticLockingLabServiceImpl.LOCK_MODE_READ,
                        PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_SHARE_NOWAIT, SELECT_NOWAIT),
                LOCK_EXCEPTION,
                "55P03",
                List.of("job-1"),
                false,
                List.of(
                        new Step("A", "A locks job-1 with FOR SHARE", Map.of("sql", SELECT_SHARE_NOWAIT)),
                        new Step("B", "B reads job-1", Map.of("sql", SELECT_SHARE_NOWAIT, "jobs", "job-1")),
                        new Step(
                                "B",
                                "B fails with NOWAIT",
                                Map.of(
                                        "sql", SELECT_NOWAIT,
                                        "exception", LOCK_EXCEPTION,
                                        "sqlState", "55P03"))));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.SHARED_READ);

        assertThat(result.experiment()).isEqualTo("shared-read");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "B lock mode",
                                "String",
                                "PESSIMISTIC_READ,PESSIMISTIC_WRITE",
                                "PESSIMISTIC_READ,PESSIMISTIC_WRITE",
                                true),
                        new Calculation("B SQL contains nowait", "Boolean", "true", "true", true),
                        new Calculation("B SQL contains skip locked", "Boolean", "false", "false", true),
                        new Calculation("B exception", "String", LOCK_EXCEPTION, LOCK_EXCEPTION, true),
                        new Calculation("SQLSTATE", "String", "55P03", "55P03", true),
                        new Calculation("jobs B got", "String", "job-1", "job-1", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(5);
        assertNote(events.get(1), "sharedRead", TraceStatus.SUCCESS);
        assertNote(events.get(2), "sharedRead", TraceStatus.SUCCESS);
        assertNote(events.get(4), "sharedRead", TraceStatus.SUCCESS);
        assertThat(events.get(4).title())
                .isEqualTo("Checked 7 pessimistic locking facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void afterCommitLetsBReadJob1() {
        Observation observed = new Observation(
                List.of(PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_NOWAIT),
                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                List.of("job-1"),
                false,
                List.of(
                        new Step("A", "A locks job-1 with FOR UPDATE", Map.of("sql", SELECT_PLAIN)),
                        new Step("A", "A commits", Map.of()),
                        new Step("B", "B locks job-1 and gets job-1", Map.of("sql", SELECT_NOWAIT, "jobs", "job-1"))));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.AFTER_COMMIT);

        assertThat(result.experiment()).isEqualTo("after-commit");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("B lock mode", "String", "PESSIMISTIC_WRITE", "PESSIMISTIC_WRITE", true),
                        new Calculation("B SQL contains nowait", "Boolean", "true", "true", true),
                        new Calculation("B SQL contains skip locked", "Boolean", "false", "false", true),
                        new Calculation(
                                "B exception",
                                "String",
                                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                                PessimisticLockingLabServiceImpl.NO_EXCEPTION,
                                true),
                        new Calculation(
                                "SQLSTATE",
                                "String",
                                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                                PessimisticLockingLabServiceImpl.NO_SQLSTATE,
                                true),
                        new Calculation("jobs B got", "String", "job-1", "job-1", true),
                        new Calculation("rows left after cleanup", "Integer", "0", "0", true));
        fixture.assertSeedAndCleanup();
        List<TraceEvent> events = fixture.recordedEvents(5);
        assertNote(events.get(1), "afterCommit", TraceStatus.SUCCESS);
        assertThat(events.get(1).title()).isEqualTo("A commits");
        assertThat(events.get(1).data()).containsOnlyKeys("pessimisticStep").containsEntry("pessimisticStep", "A");
        assertNote(events.get(4), "afterCommit", TraceStatus.SUCCESS);
    }

    @Test
    @Timeout(20)
    void anObservedValueThatDiffersFromTheExpectedOneMarksTheCheckedNoteAsInfo() {
        Observation observed = new Observation(
                List.of(PessimisticLockingLabServiceImpl.LOCK_MODE_WRITE),
                List.of(SELECT_PLAIN),
                LOCK_EXCEPTION,
                "55P03",
                List.of(),
                false,
                List.of(new Step("B", "B failed early", Map.of())));
        Fixture fixture = new Fixture(observed);

        PessimisticLockingLabResult result = fixture.run(PessimisticLockingExperiment.LOCK_TIMEOUT);

        assertThat(result.calculations().get(5))
                .isEqualTo(new Calculation("B waited >= 150 ms", "Boolean", "false", "true", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent checked = events.get(2);
        assertThat(checked.status()).isEqualTo(TraceStatus.INFO);
        assertThat(checked.title())
                .isEqualTo("Checked 8 pessimistic locking facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void cleanupAlwaysRunsInFinallyEvenWhenTheRunnerThrows() {
        AtomicReference<UUID> runId = new AtomicReference<>();
        AtomicReference<Seed> seed = new AtomicReference<>();
        PessimisticLockingLabServiceImpl.ExperimentRunner failing = (experiment, id, seeded) -> {
            runId.set(id);
            seed.set(seeded);
            throw new IllegalStateException("runner failed");
        };
        PessimisticLockingLabServiceImpl service =
                new PessimisticLockingLabServiceImpl(jdbcTemplate, recorder, failing);
        when(jdbcTemplate.queryForObject(
                        eq(PessimisticLockingLabServiceImpl.INSERT_RETURNING_ID), eq(Long.class), any(), any(), any()))
                .thenReturn(11L, 12L, 13L, 14L, 15L);

        assertThatThrownBy(() -> service.run(PessimisticLockingExperiment.SKIP_LOCKED))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        assertThat(seed.get()).isEqualTo(new Seed(11L, 12L, 13L, 14L, 15L));
        for (String job : PessimisticLockingLabServiceImpl.JOB_NAMES) {
            verify(jdbcTemplate)
                    .queryForObject(
                            PessimisticLockingLabServiceImpl.INSERT_RETURNING_ID,
                            Long.class,
                            runId.get(),
                            job,
                            PessimisticLockingLabServiceImpl.STATUS_NEW);
        }
        verify(jdbcTemplate).update(PessimisticLockingLabServiceImpl.DELETE_RUN, runId.get());
        verify(jdbcTemplate, never())
                .queryForObject(eq(PessimisticLockingLabServiceImpl.COUNT_RUN), eq(Long.class), any());
        verifyNoInteractions(recorder);
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(PessimisticLockingLabServiceImpl.class.getName());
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
        private UUID runId;
        private Seed seed;

        private Fixture(Observation observation) {
            this.observation = observation;
            when(jdbcTemplate.queryForObject(
                            eq(PessimisticLockingLabServiceImpl.INSERT_RETURNING_ID),
                            eq(Long.class),
                            any(),
                            any(),
                            any()))
                    .thenReturn(1L, 2L, 3L, 4L, 5L);
            when(jdbcTemplate.queryForObject(eq(PessimisticLockingLabServiceImpl.COUNT_RUN), eq(Long.class), any()))
                    .thenReturn(0L);
        }

        private PessimisticLockingLabResult run(PessimisticLockingExperiment experiment) {
            PessimisticLockingLabServiceImpl service =
                    new PessimisticLockingLabServiceImpl(jdbcTemplate, recorder, (exp, id, seeded) -> {
                        this.runId = id;
                        this.seed = seeded;
                        return observation;
                    });
            return service.run(experiment);
        }

        private void assertSeedAndCleanup() {
            assertThat(seed).isEqualTo(new Seed(1L, 2L, 3L, 4L, 5L));
            InOrder order = inOrder(jdbcTemplate);
            for (String job : PessimisticLockingLabServiceImpl.JOB_NAMES) {
                order.verify(jdbcTemplate)
                        .queryForObject(
                                PessimisticLockingLabServiceImpl.INSERT_RETURNING_ID,
                                Long.class,
                                runId,
                                job,
                                PessimisticLockingLabServiceImpl.STATUS_NEW);
            }
            order.verify(jdbcTemplate).update(PessimisticLockingLabServiceImpl.DELETE_RUN, runId);
            order.verify(jdbcTemplate).queryForObject(PessimisticLockingLabServiceImpl.COUNT_RUN, Long.class, runId);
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
