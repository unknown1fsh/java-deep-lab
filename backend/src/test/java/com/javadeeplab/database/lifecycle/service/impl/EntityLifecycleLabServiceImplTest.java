package com.javadeeplab.database.lifecycle.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult;
import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult.Calculation;
import com.javadeeplab.database.lifecycle.entity.LabNote;
import com.javadeeplab.database.lifecycle.model.EntityLifecycleLabExperiment;
import com.javadeeplab.shared.exception.ResourceNotFoundException;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceEvent;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.persistence.EntityManager;

class EntityLifecycleLabServiceImplTest {

    @Test
    @Timeout(5)
    void anUnknownSlugIsNotFound() {
        assertThatThrownBy(() -> EntityLifecycleLabExperiment.fromSlug("pattern-regex"))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessageContaining("Entity lifecycle experiment");
    }

    @Test
    @Timeout(5)
    void lifecycleTraceBuildsCumulativeStepsWithTheExpectedDataShape() {
        LifecycleTrace trace = new LifecycleTrace();
        trace.add("new", "TRANSIENT", false, null, "new LabNote is transient");
        trace.add("persist", "MANAGED", true, 7L, "persist put it in the context");
        trace.add("flush", "MANAGED", true, 7L, "flush ran the INSERT");
        List<LifecycleTrace.Step> steps = trace.steps();

        assertThat(steps).extracting(LifecycleTrace.Step::seq).containsExactly(1, 2, 3);
        assertThat(steps).extracting(LifecycleTrace.Step::operation).containsExactly("new", "persist", "flush");
        assertThat(trace.current()).isEqualTo("MANAGED");

        Map<String, Object> first = LifecycleTrace.asMap(steps.subList(0, 1));
        assertThat(first).containsOnlyKeys("entity", "steps", "current");
        assertThat(first).containsEntry("entity", "LabNote").containsEntry("current", "TRANSIENT");
        List<Map<String, Object>> firstSteps = stepRows(first);
        assertThat(firstSteps).hasSize(1);
        assertThat(firstSteps.get(0)).containsOnlyKeys("seq", "operation", "state", "contains", "id", "note");
        assertThat(firstSteps.get(0))
                .containsEntry("seq", 1)
                .containsEntry("operation", "new")
                .containsEntry("state", "TRANSIENT")
                .containsEntry("contains", false)
                .containsEntry("id", null)
                .containsEntry("note", "new LabNote is transient");
        assertThat(firstSteps.get(0).get("id")).isNull();

        Map<String, Object> second = LifecycleTrace.asMap(steps.subList(0, 2));
        assertThat(second).containsEntry("current", "MANAGED");
        List<Map<String, Object>> secondSteps = stepRows(second);
        assertThat(secondSteps).hasSize(2);
        assertThat(secondSteps.get(1))
                .containsEntry("seq", 2)
                .containsEntry("operation", "persist")
                .containsEntry("state", "MANAGED")
                .containsEntry("contains", true)
                .containsEntry("id", "7");
        assertThat(secondSteps.get(1).get("id")).isInstanceOf(String.class);

        Map<String, Object> third = LifecycleTrace.asMap(steps.subList(0, 3));
        assertThat(stepRows(third)).hasSize(3);
        assertThat(third).containsEntry("current", "MANAGED");
    }

    @Test
    @Timeout(20)
    void persistFlushRecordsOneObservedNotePerLifecycleStepAndTheCheckedFacts() {
        EntityManager entityManager = mock(EntityManager.class);
        when(entityManager.contains(any())).thenReturn(false, true, true);
        doAnswer(invocation -> {
                    LabNote note = invocation.getArgument(0);
                    note.setId(42L);
                    return null;
                })
                .when(entityManager)
                .persist(any(LabNote.class));
        TransactionStatus status = mock(TransactionStatus.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(status);
        TraceRecorder recorder = mock(TraceRecorder.class);
        EntityLifecycleLabServiceImpl service =
                new EntityLifecycleLabServiceImpl(entityManager, transactionManager, recorder);

        EntityLifecycleLabResult result = service.run(EntityLifecycleLabExperiment.PERSIST_FLUSH);

        assertThat(result.experiment()).isEqualTo("persist-flush");
        assertThat(result.calculations()).hasSize(3);
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("contains before persist", "Boolean", "false", "false", true),
                        new Calculation("contains after persist", "Boolean", "true", "true", true),
                        new Calculation("id after flush is assigned", "Boolean", "true", "true", true));
        verify(status).setRollbackOnly();

        List<TraceEvent> events = recorded(recorder, 4);
        for (int i = 0; i < 3; i++) {
            TraceEvent event = events.get(i);
            assertThat(event.eventType()).isEqualTo(EventType.NOTE);
            assertThat(event.layer()).isEqualTo(Layer.SERVICE);
            assertThat(event.observationType()).isEqualTo(ObservationType.OBSERVED);
            assertThat(event.className()).isEqualTo(EntityLifecycleLabServiceImpl.class.getName());
            assertThat(event.methodName()).isEqualTo("persistFlush");
            assertThat(event.status()).isEqualTo(TraceStatus.SUCCESS);
            assertThat(event.explanation()).isNotBlank();
            assertThat(event.data()).containsOnlyKeys("lifecycle");

            Map<String, Object> lifecycle = lifecycle(event);
            assertThat(lifecycle).containsOnlyKeys("entity", "steps", "current");
            assertThat(lifecycle).containsEntry("entity", "LabNote");
            List<Map<String, Object>> steps = stepRows(lifecycle);
            assertThat(steps).hasSize(i + 1);
            assertThat(steps)
                    .allSatisfy(step ->
                            assertThat(step).containsOnlyKeys("seq", "operation", "state", "contains", "id", "note"));
            assertThat(steps.get(i)).containsEntry("seq", i + 1);
        }
        assertThat(events.get(0).title())
                .isEqualTo("LabNote lifecycle step 1: new is TRANSIENT (contains=false, id=-)");
        assertThat(events.get(1).title())
                .isEqualTo("LabNote lifecycle step 2: persist is MANAGED (contains=true, id=42)");
        assertThat(events.get(2).title())
                .isEqualTo("LabNote lifecycle step 3: flush is MANAGED (contains=true, id=42)");

        Map<String, Object> firstLifecycle = lifecycle(events.get(0));
        assertThat(firstLifecycle).containsEntry("current", "TRANSIENT");
        assertThat(stepRows(firstLifecycle).get(0))
                .containsEntry("operation", "new")
                .containsEntry("state", "TRANSIENT")
                .containsEntry("contains", false)
                .containsEntry("id", null);

        Map<String, Object> thirdLifecycle = lifecycle(events.get(2));
        assertThat(thirdLifecycle).containsEntry("current", "MANAGED");
        assertThat(stepRows(thirdLifecycle))
                .extracting(step -> step.get("operation"))
                .containsExactly("new", "persist", "flush");
        assertThat(stepRows(thirdLifecycle))
                .extracting(step -> step.get("state"))
                .containsExactly("TRANSIENT", "MANAGED", "MANAGED");
        assertThat(stepRows(thirdLifecycle))
                .extracting(step -> step.get("contains"))
                .containsExactly(false, true, true);
        assertThat(stepRows(thirdLifecycle)).extracting(step -> step.get("id")).containsExactly(null, "42", "42");

        TraceEvent checked = events.get(3);
        assertThat(checked.eventType()).isEqualTo(EventType.NOTE);
        assertThat(checked.layer()).isEqualTo(Layer.SERVICE);
        assertThat(checked.observationType()).isEqualTo(ObservationType.OBSERVED);
        assertThat(checked.className()).isEqualTo(EntityLifecycleLabServiceImpl.class.getName());
        assertThat(checked.methodName()).isEqualTo("persistFlush");
        assertThat(checked.status()).isEqualTo(TraceStatus.SUCCESS);
        assertThat(checked.title()).isEqualTo("Checked 3 entity lifecycle facts; 0 differ from the observed results");
        assertThat(checked.explanation()).isNotBlank();
        assertThat(checked.data()).containsOnlyKeys("calculations");
        assertThat(calculationRows(checked)).hasSize(3).allSatisfy(row -> {
            assertThat(row).containsOnlyKeys("expression", "type", "value", "expected", "exact");
            assertThat(row).containsEntry("exact", true);
        });
    }

    @Test
    @Timeout(20)
    void dirtyCheckingRecordsTheVersionBeforeAndAfterTheManagedChange() {
        EntityManager entityManager = mock(EntityManager.class);
        when(entityManager.contains(any())).thenReturn(false, true, true, true, true);
        AtomicReference<LabNote> persisted = new AtomicReference<>();
        doAnswer(invocation -> {
                    LabNote note = invocation.getArgument(0);
                    note.setId(9L);
                    persisted.set(note);
                    return null;
                })
                .when(entityManager)
                .persist(any(LabNote.class));
        doAnswer(invocation -> {
                    LabNote note = persisted.get();
                    if (note != null && note.getId() != null) {
                        if (note.getVersion() == null) {
                            note.setVersion(0L);
                        } else if ("changed".equals(note.getTitle())) {
                            note.setVersion(note.getVersion() + 1);
                        }
                    }
                    return null;
                })
                .when(entityManager)
                .flush();
        TransactionStatus status = mock(TransactionStatus.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        when(transactionManager.getTransaction(any())).thenReturn(status);
        TraceRecorder recorder = mock(TraceRecorder.class);
        EntityLifecycleLabServiceImpl service =
                new EntityLifecycleLabServiceImpl(entityManager, transactionManager, recorder);

        EntityLifecycleLabResult result = service.run(EntityLifecycleLabExperiment.DIRTY_CHECKING);

        assertThat(result.experiment()).isEqualTo("dirty-checking");
        assertThat(result.calculations())
                .containsExactly(
                        new Calculation("version after persist and flush", "Integer", "0", "0", true),
                        new Calculation("version after managed change flush", "Integer", "1", "1", true),
                        new Calculation("title after managed change flush", "String", "changed", "changed", true));
        verify(status).setRollbackOnly();

        List<TraceEvent> events = recorded(recorder, 6);
        assertThat(events.subList(0, 5))
                .allSatisfy(event -> assertThat(event.methodName()).isEqualTo("dirtyChecking"));
        assertThat(stepRows(lifecycle(events.get(4))))
                .extracting(step -> step.get("operation"))
                .containsExactly("new", "persist", "flush", "change", "flush");
        assertThat(stepRows(lifecycle(events.get(4))))
                .extracting(step -> step.get("state"))
                .containsOnly("TRANSIENT", "MANAGED");
        assertThat(lifecycle(events.get(4))).containsEntry("current", "MANAGED");
        TraceEvent checked = events.get(5);
        assertThat(checked.title()).isEqualTo("Checked 3 entity lifecycle facts; 0 differ from the observed results");
        assertThat(calculationRows(checked))
                .hasSize(3)
                .allSatisfy(row -> assertThat(row).containsEntry("exact", true));
    }

    private static List<TraceEvent> recorded(TraceRecorder recorder, int expectedEvents) {
        ArgumentCaptor<TraceEvent.TraceEventBuilder> captor =
                ArgumentCaptor.forClass(TraceEvent.TraceEventBuilder.class);
        verify(recorder, times(expectedEvents)).record(captor.capture());
        return captor.getAllValues().stream()
                .map(TraceEvent.TraceEventBuilder::build)
                .toList();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> lifecycle(TraceEvent event) {
        return (Map<String, Object>) event.data().get("lifecycle");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> stepRows(Map<String, Object> lifecycle) {
        return (List<Map<String, Object>>) lifecycle.get("steps");
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> calculationRows(TraceEvent event) {
        return (List<Map<String, Object>>) event.data().get("calculations");
    }
}
