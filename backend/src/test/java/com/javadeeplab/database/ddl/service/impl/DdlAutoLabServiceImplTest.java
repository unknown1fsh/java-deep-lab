package com.javadeeplab.database.ddl.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;

import com.javadeeplab.database.ddl.dto.DdlAutoLabResult;
import com.javadeeplab.database.ddl.dto.DdlAutoLabResult.Calculation;
import com.javadeeplab.database.ddl.model.DdlAutoExperiment;
import com.javadeeplab.database.ddl.service.impl.SchemaToolRunner.ConflictOutcome;
import com.javadeeplab.database.ddl.service.impl.SchemaToolRunner.UpdateScript;
import com.javadeeplab.database.ddl.service.impl.SchemaToolRunner.ValidationOutcome;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

class DdlAutoLabServiceImplTest {

    private static final List<String> V14_COLUMNS = List.of("id", "name");
    private static final String NICKNAME_SCRIPT =
            "alter table if exists lab_ddl_customer add column nickname varchar(60);\n";
    private static final String RENAME_SCRIPT =
            "alter table if exists lab_ddl_customer add column full_name varchar(40) not null;\n";
    private static final String LENGTH_SCRIPT =
            "alter table if exists lab_ddl_customer alter column name set data type varchar(100);\n";

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> DdlAutoExperiment.fromSlug("ddl-auto-sometimes"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Ddl-auto experiment");
    }

    @Test
    @Timeout(10)
    void updateScriptReportsOneAddColumnStatementAndUnchangedSchema() {
        Fixture fixture = new Fixture();
        when(fixture.runner.updateScript(DdlAutoLabServiceImpl.MAPPING_V2))
                .thenReturn(script(
                        NICKNAME_SCRIPT, "alter table if exists lab_ddl_customer add column nickname varchar(60)"));

        DdlAutoLabResult result = fixture.service().run(DdlAutoExperiment.UPDATE_SCRIPT);

        assertThat(result.experiment()).isEqualTo("update-script");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("update statements", "Integer", "1", "1", true),
                        new Calculation("statement adds column nickname", "Boolean", "true", "true", true),
                        new Calculation("statement drops or alters anything", "Boolean", "false", "false", true),
                        new Calculation("schema unchanged after request", "Boolean", "true", "true", true));
        verify(fixture.columnsReader, times(1)).columnsOf(DdlAutoLabServiceImpl.TABLE);

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent script = events.get(0);
        assertNote(script, "updateScript", TraceStatus.SUCCESS);
        assertThat(script.title())
                .isEqualTo("Hibernate update script for labs-ddl/customer-v2-nickname.orm.xml:"
                        + " 1 statement(s) generated, none executed against the database");
        assertThat(script.explanation()).isNotBlank();
        assertThat(script.data())
                .containsOnlyKeys("step", "experiment", "mapping", "sqlStatements", "statements", "script", "columns")
                .containsEntry("step", "script")
                .containsEntry("experiment", "update-script")
                .containsEntry("mapping", DdlAutoLabServiceImpl.MAPPING_V2)
                .containsEntry("sqlStatements", 1)
                .containsEntry(
                        "statements", List.of("alter table if exists lab_ddl_customer add column nickname varchar(60)"))
                .containsEntry("script", NICKNAME_SCRIPT)
                .containsEntry("columns", V14_COLUMNS);

        TraceEvent checked = events.get(1);
        assertNote(checked, "updateScript", TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 4 ddl-auto facts; 0 differ from the observed results");
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertAllExact(checked);
    }

    @Test
    @Timeout(10)
    void renameTrapAddsFullNameNotNullAndNeverDropsName() {
        Fixture fixture = new Fixture();
        when(fixture.runner.updateScript(DdlAutoLabServiceImpl.MAPPING_V3))
                .thenReturn(script(
                        RENAME_SCRIPT,
                        "alter table if exists lab_ddl_customer add column full_name varchar(40) not null"));

        DdlAutoLabResult result = fixture.service().run(DdlAutoExperiment.RENAME_TRAP);

        assertThat(result.experiment()).isEqualTo("rename-trap");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("adds column full_name", "Boolean", "true", "true", true),
                        new Calculation("drops column name", "Boolean", "false", "false", true),
                        new Calculation("statement adds NOT NULL full_name", "Boolean", "true", "true", true),
                        new Calculation("schema unchanged after request", "Boolean", "true", "true", true));

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent script = events.get(0);
        assertNote(script, "renameTrap", TraceStatus.SUCCESS);
        assertThat(script.title())
                .isEqualTo("Hibernate update script for labs-ddl/customer-v3-renamed.orm.xml:"
                        + " 1 statement(s) generated, none executed against the database");
        assertThat(script.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "mapping",
                        "sqlStatements",
                        "statements",
                        "script",
                        "addsNotNullFullName",
                        "dropsColumnName",
                        "columns")
                .containsEntry("step", "script")
                .containsEntry("experiment", "rename-trap")
                .containsEntry("mapping", DdlAutoLabServiceImpl.MAPPING_V3)
                .containsEntry("addsNotNullFullName", true)
                .containsEntry("dropsColumnName", false)
                .containsEntry("columns", V14_COLUMNS);
        assertAllExact(events.get(1));
    }

    @Test
    @Timeout(10)
    void flywayConflictReports42701ZeroHistoryRowsAndUnchangedSchema() {
        Fixture fixture = new Fixture();
        UpdateScript script =
                script(NICKNAME_SCRIPT, "alter table if exists lab_ddl_customer add column nickname varchar(60)");
        ConflictOutcome conflict = new ConflictOutcome(script, true, "42701", 0, true);
        when(fixture.runner.flywayConflict(DdlAutoLabServiceImpl.MAPPING_V2)).thenReturn(conflict);

        DdlAutoLabResult result = fixture.service().run(DdlAutoExperiment.FLYWAY_CONFLICT);

        assertThat(result.experiment()).isEqualTo("flyway-conflict");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("update DDL applied in tx", "Boolean", "true", "true", true),
                        new Calculation("flyway ALTER SQLSTATE", "String", "42701", "42701", true),
                        new Calculation("history rows mentioning nickname", "Integer", "0", "0", true),
                        new Calculation("schema unchanged after request", "Boolean", "true", "true", true));

        List<TraceEvent> events = fixture.recordedEvents(3);
        TraceEvent scriptNote = events.get(0);
        assertNote(scriptNote, "flywayConflict", TraceStatus.SUCCESS);
        assertThat(scriptNote.data())
                .containsEntry("step", "script")
                .containsEntry("mapping", DdlAutoLabServiceImpl.MAPPING_V2)
                .containsEntry("script", NICKNAME_SCRIPT);

        TraceEvent conflictNote = events.get(1);
        assertNote(conflictNote, "flywayConflict", TraceStatus.SUCCESS);
        assertThat(conflictNote.title())
                .isEqualTo("Hibernate update DDL applied inside a transaction, then the Flyway-style ALTER"
                        + " failed with SQLSTATE 42701; the transaction was rolled back");
        assertThat(conflictNote.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "updateDdlAppliedInTx",
                        "flywaySqlState",
                        "historyRowsMentioningNickname",
                        "rolledBack")
                .containsEntry("step", "conflict")
                .containsEntry("experiment", "flyway-conflict")
                .containsEntry("updateDdlAppliedInTx", true)
                .containsEntry("flywaySqlState", "42701")
                .containsEntry("historyRowsMentioningNickname", 0)
                .containsEntry("rolledBack", true);
        assertAllExact(events.get(2));
    }

    @Test
    @Timeout(10)
    void validateCatchesMissingNicknameButNotLengthChangeWhileUpdateEmitsStatement() {
        Fixture fixture = new Fixture();
        when(fixture.runner.validate(DdlAutoLabServiceImpl.MAPPING_V2))
                .thenReturn(new ValidationOutcome(
                        "SchemaManagementException",
                        "Schema validation: missing column [nickname] in table [lab_ddl_customer]"));
        when(fixture.runner.validate(DdlAutoLabServiceImpl.MAPPING_V4)).thenReturn(ValidationOutcome.none());
        when(fixture.runner.updateScript(DdlAutoLabServiceImpl.MAPPING_V4))
                .thenReturn(script(
                        LENGTH_SCRIPT,
                        "alter table if exists lab_ddl_customer alter column name set data type varchar(100)"));

        DdlAutoLabResult result = fixture.service().run(DdlAutoExperiment.VALIDATE);

        assertThat(result.experiment()).isEqualTo("validate");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation(
                                "validate exception",
                                "String",
                                "SchemaManagementException",
                                "SchemaManagementException",
                                true),
                        new Calculation("message mentions nickname", "Boolean", "true", "true", true),
                        new Calculation("validate catches length change", "Boolean", "false", "false", true),
                        new Calculation("update emits statement for length change", "Boolean", "true", "true", true),
                        new Calculation("schema unchanged after request", "Boolean", "true", "true", true));

        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent validate = events.get(0);
        assertNote(validate, "validate", TraceStatus.SUCCESS);
        assertThat(validate.title())
                .isEqualTo("Hibernate validate with mapping v2 raised SchemaManagementException;"
                        + " validate with mapping v4 (name length 100) caught the length change: false");
        assertThat(validate.data())
                .containsOnlyKeys(
                        "step",
                        "experiment",
                        "mapping",
                        "validateException",
                        "validateMessage",
                        "lengthMapping",
                        "lengthValidateException",
                        "lengthValidateMessage",
                        "lengthUpdateStatements",
                        "lengthUpdateScript",
                        "columns")
                .containsEntry("step", "validate")
                .containsEntry("experiment", "validate")
                .containsEntry("validateException", "SchemaManagementException")
                .containsEntry(
                        "validateMessage", "Schema validation: missing column [nickname] in table [lab_ddl_customer]")
                .containsEntry("lengthValidateException", "none")
                .containsEntry("lengthUpdateStatements", 1)
                .containsEntry("lengthUpdateScript", LENGTH_SCRIPT)
                .containsEntry("columns", V14_COLUMNS);
        assertAllExact(events.get(1));
    }

    @Test
    @Timeout(10)
    void aChangedSchemaMakesTheSchemaRowInexactAndTheCheckedNoteInfo() {
        Fixture fixture = new Fixture();
        when(fixture.runner.updateScript(DdlAutoLabServiceImpl.MAPPING_V2))
                .thenReturn(script(
                        NICKNAME_SCRIPT, "alter table if exists lab_ddl_customer add column nickname varchar(60)"));
        when(fixture.columnsReader.columnsOf(DdlAutoLabServiceImpl.TABLE))
                .thenReturn(List.of("id", "name", "nickname"));

        DdlAutoLabResult result = fixture.service().run(DdlAutoExperiment.UPDATE_SCRIPT);

        assertThat(result.calculations().get(3))
                .isEqualTo(new Calculation("schema unchanged after request", "Boolean", "false", "true", false));
        List<TraceEvent> events = fixture.recordedEvents(2);
        TraceEvent checked = events.get(1);
        assertNote(checked, "updateScript", TraceStatus.INFO);
        assertThat(checked.title()).isEqualTo("Checked 4 ddl-auto facts; 1 differ from the observed results");
        assertThat(calculationRows(checked).get(3))
                .containsEntry("expression", "schema unchanged after request")
                .containsEntry("value", "false")
                .containsEntry("expected", "true")
                .containsEntry("exact", false);
    }

    private static UpdateScript script(String text, String... statements) {
        return new UpdateScript(text, List.of(statements));
    }

    private static void assertNote(TraceEvent event, String methodName, TraceStatus status) {
        assertThat(event.eventType()).isEqualTo(EventType.NOTE);
        assertThat(event.layer()).isEqualTo(Layer.SERVICE);
        assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(event.className()).isEqualTo(DdlAutoLabServiceImpl.class.getName());
        assertThat(event.methodName()).isEqualTo(methodName);
        assertThat(event.status()).isEqualTo(status);
        assertThat(event.explanation()).isNotBlank();
    }

    private static void assertAllExact(TraceEvent checked) {
        assertThat(calculationRows(checked)).isNotEmpty().allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
            assertThat(row.get("value")).isEqualTo(row.get("expected"));
        });
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }

    private static final class Fixture {

        private final SchemaToolRunner runner = mock(SchemaToolRunner.class);
        private final SchemaColumnsReader columnsReader = mock(SchemaColumnsReader.class);
        private final TraceRecorder recorder = mock(TraceRecorder.class);

        Fixture() {
            when(columnsReader.columnsOf(DdlAutoLabServiceImpl.TABLE)).thenReturn(V14_COLUMNS);
        }

        private DdlAutoLabServiceImpl service() {
            return new DdlAutoLabServiceImpl(runner, columnsReader, recorder);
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
