package com.javadeeplab.database.fkindex.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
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

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;

import com.javadeeplab.database.fkindex.dto.FkIndexLabResult;
import com.javadeeplab.database.fkindex.dto.FkIndexLabResult.Calculation;
import com.javadeeplab.database.fkindex.model.FkIndexExperiment;
import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl.DeleteResult;
import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl.MissingForeignKey;
import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl.Observation;
import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl.StateCheck;
import com.javadeeplab.database.fkindex.service.impl.FkIndexLabServiceImpl.Step;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class FkIndexLabServiceImplTest {

    private final JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
    private final TraceRecorder recorder = mock(TraceRecorder.class);

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> FkIndexExperiment.fromSlug("index"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Foreign key index experiment");
    }

    @Test
    @Timeout(5)
    void everyExperimentHasASlugAndAMethodName() {
        assertThat(FkIndexExperiment.values())
                .extracting(FkIndexExperiment::slug)
                .containsExactly("no-index", "with-index", "batch-delete", "find-missing");
        assertThat(FkIndexExperiment.values())
                .extracting(FkIndexLabServiceImpl::methodName)
                .containsExactly("noIndex", "withIndex", "batchDelete", "findMissing");
        for (FkIndexExperiment experiment : FkIndexExperiment.values()) {
            assertThat(FkIndexExperiment.fromSlug(experiment.slug())).isEqualTo(experiment);
        }
    }

    @Test
    @Timeout(5)
    void indexNamesAreUniquePerRequest() {
        UUID first = UUID.fromString("ab12cd34-5678-4abc-9def-0123456789ab");
        UUID second = UUID.fromString("ab12cd35-5678-4abc-9def-0123456789ab");
        assertThat(FkIndexLabServiceImpl.indexName(first)).isEqualTo("lab_fk_idx_ab12cd34");
        assertThat(FkIndexLabServiceImpl.indexName(second)).isEqualTo("lab_fk_idx_ab12cd35");
        assertThat(FkIndexLabServiceImpl.indexName(UUID.randomUUID())).matches("lab_fk_idx_[0-9a-f]{8}");
    }

    @Test
    @Timeout(5)
    void sqlHelpersRecogniseLabStatementsAndSqlStateWalksTheCauseChain() {
        assertThat(FkIndexLabServiceImpl.normalizeSql("  DELETE FROM\n lab_fk_parent WHERE id = ? "))
                .isEqualTo("delete from lab_fk_parent where id = ?");
        assertThat(FkIndexLabServiceImpl.normalizeSql(null)).isEmpty();
        assertThat(FkIndexLabServiceImpl.isLabStatement(FkIndexLabServiceImpl.DELETE_ONE))
                .isTrue();
        assertThat(FkIndexLabServiceImpl.isLabStatement("CREATE INDEX lab_fk_idx_ab12cd34 ON lab_fk_child (parent_id)"))
                .isTrue();
        assertThat(FkIndexLabServiceImpl.isLabStatement(FkIndexLabServiceImpl.MISSING_FK_INDEX_QUERY))
                .isTrue();
        assertThat(FkIndexLabServiceImpl.isLabStatement("SELECT pg_backend_pid()"))
                .isFalse();
        assertThat(FkIndexLabServiceImpl.isLabStatement(null)).isFalse();
        assertThat(FkIndexLabServiceImpl.sqlState(
                        new IllegalStateException("wrapped", new SQLException("duplicate key", "23505"))))
                .isEqualTo("23505");
        assertThat(FkIndexLabServiceImpl.sqlState(new SQLException("no state"))).isEqualTo("none");
        assertThat(FkIndexLabServiceImpl.sqlState(new IllegalStateException("no cause")))
                .isEqualTo("none");
    }

    @Test
    @Timeout(5)
    void missingForeignKeyColumnsAreComparedAsText() {
        assertThat(FkIndexLabServiceImpl.calculations(
                        FkIndexExperiment.FIND_MISSING,
                        new Observation(List.of(), null, null, List.of(new MissingForeignKey("other", "fk", "col"))),
                        new StateCheck(1000, 50000, 0)))
                .contains(
                        new Calculation("table", "String", "other", "lab_fk_child", false),
                        new Calculation("constraint", "String", "fk", "lab_fk_child_parent_fk", false),
                        new Calculation("leading FK column", "String", "col", "parent_id", false));
    }

    @Test
    @Timeout(20)
    void noIndexReportsOneChildSeqScanOneDeletedRowAndUnchangedTables() {
        Observation observation = new Observation(
                List.of(new Step("DELETE without index", Map.of("fkStep", "delete-without-index", "sql", "_"))),
                new DeleteResult(0, 1, 0, 0, 1, "sql"),
                null,
                List.of());
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.NO_INDEX);

        assertThat(result.experiment()).isEqualTo("no-index");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("child seq_scan delta", "Integer", "1", "1", true),
                        new Calculation("child idx_scan delta", "Integer", "0", "0", true),
                        new Calculation("deleted rows", "Integer", "1", "1", true),
                        new Calculation("lab_fk_parent rows after request", "Integer", "1000", "1000", true),
                        new Calculation("lab_fk_child rows after request", "Integer", "50000", "50000", true),
                        new Calculation("rows unchanged after request", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(0), "noIndex", TraceStatus.SUCCESS);
        assertThat(events.get(0).data()).containsEntry("fkStep", "delete-without-index");
        TraceEvent rollback = events.get(1);
        assertNote(rollback, "noIndex", TraceStatus.SUCCESS);
        assertThat(rollback.title()).isEqualTo("Rolled back the transaction: 0 lab indexes left on lab_fk_child");
        assertThat(rollback.data())
                .containsOnlyKeys("fkStep", "indexName", "labIndexesLeft")
                .containsEntry("fkStep", "rollback")
                .containsEntry("labIndexesLeft", 0);
        assertThat(rollback.data().get("indexName")).isEqualTo(fixture.indexName);
        TraceEvent checked = events.get(2);
        assertNote(checked, "noIndex", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 7 foreign key index facts; 0 differ from the observed results");
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(7).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
        verify(jdbcTemplate, times(1)).queryForObject(eq(FkIndexLabServiceImpl.COUNT_PARENTS), eq(Long.class));
        verify(jdbcTemplate, times(1)).queryForObject(eq(FkIndexLabServiceImpl.COUNT_CHILDREN), eq(Long.class));
        verify(jdbcTemplate, times(1)).queryForObject(eq(FkIndexLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class));
    }

    @Test
    @Timeout(20)
    void withIndexReportsOneIdxScanNoSeqScanAndUnchangedTables() {
        Observation observation = new Observation(
                List.of(
                        new Step("CREATE INDEX", Map.of("fkStep", "create-index")),
                        new Step("DELETE with index", Map.of("fkStep", "delete-with-index"))),
                null,
                new DeleteResult(0, 0, 0, 1, 1, "sql"),
                List.of());
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.WITH_INDEX);

        assertThat(result.experiment()).isEqualTo("with-index");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("child seq_scan delta", "Integer", "0", "0", true),
                        new Calculation("child idx_scan delta", "Integer", "1", "1", true),
                        new Calculation("deleted rows", "Integer", "1", "1", true),
                        new Calculation("lab_fk_parent rows after request", "Integer", "1000", "1000", true),
                        new Calculation("lab_fk_child rows after request", "Integer", "50000", "50000", true),
                        new Calculation("rows unchanged after request", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(4);
        assertNote(events.get(0), "withIndex", TraceStatus.SUCCESS);
        assertNote(events.get(1), "withIndex", TraceStatus.SUCCESS);
        assertThat(events.get(1).data()).containsEntry("fkStep", "delete-with-index");
        assertNote(events.get(3), "withIndex", TraceStatus.SUCCESS);
        assertThat(events.get(3).title())
                .isEqualTo("Checked 7 foreign key index facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void batchDeleteReportsTwentySeqScansWithoutAnIndexAndTwentyIdxScansWithOne() {
        Observation observation = new Observation(
                List.of(
                        new Step("DELETE without index", Map.of("fkStep", "delete-without-index-batch")),
                        new Step("CREATE INDEX", Map.of("fkStep", "create-index")),
                        new Step("DELETE with index", Map.of("fkStep", "delete-with-index-batch"))),
                new DeleteResult(0, 20, 0, 0, 20, "sql"),
                new DeleteResult(0, 0, 0, 20, 20, "sql"),
                List.of());
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.BATCH_DELETE);

        assertThat(result.experiment()).isEqualTo("batch-delete");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("without index seq_scan delta", "Integer", "20", "20", true),
                        new Calculation("without index idx_scan delta", "Integer", "0", "0", true),
                        new Calculation("without index deleted rows", "Integer", "20", "20", true),
                        new Calculation("with index seq_scan delta", "Integer", "0", "0", true),
                        new Calculation("with index idx_scan delta", "Integer", "20", "20", true),
                        new Calculation("with index deleted rows", "Integer", "20", "20", true),
                        new Calculation("lab_fk_parent rows after request", "Integer", "1000", "1000", true),
                        new Calculation("lab_fk_child rows after request", "Integer", "50000", "50000", true),
                        new Calculation("rows unchanged after request", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(5);
        for (int i = 0; i < 3; i++) {
            assertNote(events.get(i), "batchDelete", TraceStatus.SUCCESS);
        }
        assertThat(events.get(0).data()).containsEntry("fkStep", "delete-without-index-batch");
        assertThat(events.get(1).data()).containsEntry("fkStep", "create-index");
        assertThat(events.get(2).data()).containsEntry("fkStep", "delete-with-index-batch");
        assertNote(events.get(4), "batchDelete", TraceStatus.SUCCESS);
        assertThat(events.get(4).title())
                .isEqualTo("Checked 10 foreign key index facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void findMissingReportsTheSingleForeignKeyWithoutAMatchingLeadingIndex() {
        Observation observation = new Observation(
                List.of(new Step("catalog query", Map.of("fkStep", "find-missing"))),
                null,
                null,
                List.of(new MissingForeignKey("lab_fk_child", "lab_fk_child_parent_fk", "parent_id")));
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.FIND_MISSING);

        assertThat(result.experiment()).isEqualTo("find-missing");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("missing FK index rows", "Integer", "1", "1", true),
                        new Calculation("table", "String", "lab_fk_child", "lab_fk_child", true),
                        new Calculation(
                                "constraint", "String", "lab_fk_child_parent_fk", "lab_fk_child_parent_fk", true),
                        new Calculation("leading FK column", "String", "parent_id", "parent_id", true),
                        new Calculation("lab_fk_parent rows after request", "Integer", "1000", "1000", true),
                        new Calculation("lab_fk_child rows after request", "Integer", "50000", "50000", true),
                        new Calculation("rows unchanged after request", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertNote(events.get(0), "findMissing", TraceStatus.SUCCESS);
        assertThat(events.get(0).data()).containsEntry("fkStep", "find-missing");
        assertNote(events.get(2), "findMissing", TraceStatus.SUCCESS);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 8 foreign key index facts; 0 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void findMissingWithNoRowsMarksTheStringChecksFalseAndTheCheckedNoteInfo() {
        Observation observation = new Observation(
                List.of(new Step("catalog query", Map.of("fkStep", "find-missing"))), null, null, List.of());
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.FIND_MISSING);

        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("missing FK index rows", "Integer", "0", "1", false),
                        new Calculation("table", "String", "", "lab_fk_child", false),
                        new Calculation("constraint", "String", "", "lab_fk_child_parent_fk", false),
                        new Calculation("leading FK column", "String", "", "parent_id", false),
                        new Calculation("lab_fk_parent rows after request", "Integer", "1000", "1000", true),
                        new Calculation("lab_fk_child rows after request", "Integer", "50000", "50000", true),
                        new Calculation("rows unchanged after request", "Boolean", "true", "true", true),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 8 foreign key index facts; 4 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void aWrongSeqScanDeltaIsReportedAsNotExact() {
        Observation observation = new Observation(
                List.of(new Step("DELETE without index", Map.of("fkStep", "delete-without-index"))),
                new DeleteResult(0, 0, 0, 0, 1, "sql"),
                null,
                List.of());
        Fixture fixture = new Fixture(observation);

        FkIndexLabResult result = fixture.run(FkIndexExperiment.NO_INDEX);

        assertThat(result.calculations().getFirst())
                .isEqualTo(new Calculation("child seq_scan delta", "Integer", "0", "1", false));
        List<TraceEvent> events = fixture.recordedEvents(3);
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 foreign key index facts; 1 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void aChangedRowCountMarksRowsUnchangedFalseAndALeftoverIndexIsNotExact() {
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_PARENTS), eq(Long.class)))
                .thenReturn(999L);
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_CHILDREN), eq(Long.class)))
                .thenReturn(50000L);
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class)))
                .thenReturn(1L);
        Observation observation = new Observation(
                List.of(new Step("DELETE without index", Map.of("fkStep", "delete-without-index"))),
                new DeleteResult(0, 1, 0, 0, 1, "sql"),
                null,
                List.of());
        FkIndexLabServiceImpl service =
                new FkIndexLabServiceImpl(jdbcTemplate, recorder, (exp, requestId, createdIndexName) -> observation);

        FkIndexLabResult result = service.run(FkIndexExperiment.NO_INDEX);

        assertThat(result.calculations())
                .contains(
                        new Calculation("lab_fk_parent rows after request", "Integer", "999", "1000", false),
                        new Calculation("rows unchanged after request", "Boolean", "false", "true", false),
                        new Calculation("lab indexes left after rollback", "Integer", "1", "0", false));
        List<TraceEvent> events = recordedEvents(3);
        assertThat(events.get(1).title()).isEqualTo("Rolled back the transaction: 1 lab indexes left on lab_fk_child");
        assertThat(events.get(2).status()).isEqualTo(TraceStatus.INFO);
        assertThat(events.get(2).title())
                .isEqualTo("Checked 7 foreign key index facts; 3 differ from the observed results");
    }

    @Test
    @Timeout(20)
    void aFailingRunnerPropagatesWithoutRecordingNotes() {
        FkIndexLabServiceImpl.ExperimentRunner failing = (experiment, requestId, indexName) -> {
            throw new IllegalStateException("runner failed");
        };
        FkIndexLabServiceImpl service = new FkIndexLabServiceImpl(jdbcTemplate, recorder, failing);

        assertThatThrownBy(() -> service.run(FkIndexExperiment.NO_INDEX))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("runner failed");

        verify(jdbcTemplate, never()).queryForObject(eq(FkIndexLabServiceImpl.COUNT_PARENTS), eq(Long.class));
        verifyNoInteractions(recorder);
    }

    @Test
    @Timeout(20)
    void nullCountsAreTreatedAsZero() {
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_PARENTS), eq(Long.class)))
                .thenReturn(null);
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_CHILDREN), eq(Long.class)))
                .thenReturn(null);
        when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class)))
                .thenReturn(null);
        Observation observation = new Observation(
                List.of(new Step("catalog query", Map.of("fkStep", "find-missing"))),
                null,
                null,
                List.of(new MissingForeignKey("lab_fk_child", "lab_fk_child_parent_fk", "parent_id")));
        FkIndexLabServiceImpl service =
                new FkIndexLabServiceImpl(jdbcTemplate, recorder, (exp, requestId, createdIndexName) -> observation);

        FkIndexLabResult result = service.run(FkIndexExperiment.FIND_MISSING);

        assertThat(result.calculations())
                .contains(
                        new Calculation("lab_fk_parent rows after request", "Integer", "0", "1000", false),
                        new Calculation("lab_fk_child rows after request", "Integer", "0", "50000", false),
                        new Calculation("lab indexes left after rollback", "Integer", "0", "0", true));
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(FkIndexLabServiceImpl.class.getName());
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

        private final Observation observation;
        private String indexName;

        private Fixture(Observation observation) {
            this.observation = observation;
            when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_PARENTS), eq(Long.class)))
                    .thenReturn(1000L);
            when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_CHILDREN), eq(Long.class)))
                    .thenReturn(50000L);
            when(jdbcTemplate.queryForObject(eq(FkIndexLabServiceImpl.COUNT_LAB_INDEXES), eq(Long.class)))
                    .thenReturn(0L);
        }

        private FkIndexLabResult run(FkIndexExperiment requested) {
            FkIndexLabServiceImpl service =
                    new FkIndexLabServiceImpl(jdbcTemplate, recorder, (exp, requestId, createdIndexName) -> {
                        assertThat(exp).isEqualTo(requested);
                        assertThat(createdIndexName).isEqualTo(FkIndexLabServiceImpl.indexName(requestId));
                        this.indexName = createdIndexName;
                        return observation;
                    });
            return service.run(requested);
        }

        private List<TraceEvent> recordedEvents(int expectedEvents) {
            return FkIndexLabServiceImplTest.this.recordedEvents(expectedEvents);
        }
    }
}
