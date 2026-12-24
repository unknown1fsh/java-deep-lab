package com.javadeeplab.database.lifecycle.service.impl;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult;
import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult.Calculation;
import com.javadeeplab.database.lifecycle.entity.LabNote;
import com.javadeeplab.database.lifecycle.model.EntityLifecycleLabExperiment;
import com.javadeeplab.database.lifecycle.service.EntityLifecycleLabService;
import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.ObservationType;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;
import com.javadeeplab.trace.service.TraceText;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;

/**
 * Runs one entity lifecycle experiment against the real {@code EntityManager} on PostgreSQL inside a
 * {@link TransactionTemplate} and marks the transaction rollback-only at the end, so no {@code lab_jpa_note} row is
 * ever committed. For every lifecycle step it records an {@code OBSERVED} note whose {@code data.lifecycle} holds the
 * cumulative step list up to that step; a final {@code OBSERVED} note carries the checked facts in
 * {@code data.calculations}. No repository or {@code save()} call is used: dirty checking and merge are observed
 * directly.
 */
@Service
public class EntityLifecycleLabServiceImpl implements EntityLifecycleLabService {

    static final String ORIGINAL_TITLE = "original";
    static final String CHANGED_TITLE = "changed";

    private static final String CLASS_NAME = EntityLifecycleLabServiceImpl.class.getName();

    private static final String TRANSIENT = "TRANSIENT";
    private static final String MANAGED = "MANAGED";
    private static final String DETACHED = "DETACHED";
    private static final String REMOVED = "REMOVED";

    @PersistenceContext
    private EntityManager entityManager;

    private final TransactionTemplate transactionTemplate;
    private final TraceRecorder recorder;

    @Autowired
    public EntityLifecycleLabServiceImpl(PlatformTransactionManager transactionManager, TraceRecorder recorder) {
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.recorder = recorder;
    }

    EntityLifecycleLabServiceImpl(
            EntityManager entityManager, PlatformTransactionManager transactionManager, TraceRecorder recorder) {
        this(transactionManager, recorder);
        this.entityManager = entityManager;
    }

    @Override
    public EntityLifecycleLabResult run(EntityLifecycleLabExperiment experiment) {
        Observed observed = switch (experiment) {
            case PERSIST_FLUSH -> transactionTemplate.execute(this::persistFlush);
            case DETACH_MERGE -> transactionTemplate.execute(this::detachMerge);
            case DIRTY_CHECKING -> transactionTemplate.execute(this::dirtyChecking);
            case REMOVE -> transactionTemplate.execute(this::remove);
        };
        String slug = experiment.slug();
        String methodName = methodName(experiment);
        List<LifecycleTrace.Step> steps = observed.steps();

        for (int i = 0; i < steps.size(); i++) {
            LifecycleTrace.Step step = steps.get(i);
            Map<String, Object> lifecycle = LifecycleTrace.asMap(steps.subList(0, i + 1));
            recorder.record(TraceRecorder.event(
                            EventType.NOTE,
                            Layer.SERVICE,
                            TraceText.get(
                                    "jpa01.step.title",
                                    step.seq(),
                                    step.operation(),
                                    step.state(),
                                    step.contains(),
                                    step.id() == null ? "-" : step.id()))
                    .observationType(ObservationType.OBSERVED)
                    .className(CLASS_NAME)
                    .methodName(methodName)
                    .explanation(TraceText.get("jpa01.explain." + step.operation()))
                    .status(TraceStatus.SUCCESS)
                    .data(Map.of("lifecycle", lifecycle)));
        }

        List<Calculation> calculations = observed.calculations();
        int mismatches = (int) calculations.stream()
                .filter(calculation -> Boolean.FALSE.equals(calculation.exact()))
                .count();
        recorder.record(TraceRecorder.event(
                        EventType.NOTE,
                        Layer.SERVICE,
                        TraceText.get("jpa01.checked.title", calculations.size(), mismatches))
                .observationType(ObservationType.OBSERVED)
                .className(CLASS_NAME)
                .methodName(methodName)
                .explanation(TraceText.get("jpa01.checked.explanation"))
                .status(mismatches == 0 ? TraceStatus.SUCCESS : TraceStatus.INFO)
                .data(Map.of(
                        "calculations",
                        calculations.stream()
                                .map(EntityLifecycleLabServiceImpl::asMap)
                                .toList())));
        return new EntityLifecycleLabResult(slug, calculations);
    }

    /** Experiment 1: a new entity is transient, persist makes it managed and flush assigns its id. */
    private Observed persistFlush(TransactionStatus status) {
        LifecycleTrace trace = new LifecycleTrace();
        LabNote note = new LabNote(ORIGINAL_TITLE);
        boolean containsBeforePersist = entityManager.contains(note);
        trace.add(
                "new",
                TRANSIENT,
                containsBeforePersist,
                null,
                "new LabNote(\"" + ORIGINAL_TITLE + "\") is transient: not in the persistence context and no id");

        entityManager.persist(note);
        boolean containsAfterPersist = entityManager.contains(note);
        trace.add(
                "persist",
                MANAGED,
                containsAfterPersist,
                note.getId(),
                "persist put the instance in the persistence context");

        entityManager.flush();
        boolean containsAfterFlush = entityManager.contains(note);
        trace.add(
                "flush",
                MANAGED,
                containsAfterFlush,
                note.getId(),
                "flush ran the INSERT and the generated id is assigned: " + note.getId());

        boolean idAssigned = note.getId() != null;
        List<Calculation> calculations = List.of(
                bool("contains before persist", containsBeforePersist, false),
                bool("contains after persist", containsAfterPersist, true),
                bool("id after flush is assigned", idAssigned, true));
        status.setRollbackOnly();
        return new Observed(trace.steps(), calculations);
    }

    /** Experiment 2: a change on a detached entity is lost on flush; merge returns a different managed instance. */
    private Observed detachMerge(TransactionStatus status) {
        LifecycleTrace trace = new LifecycleTrace();
        LabNote note = new LabNote(ORIGINAL_TITLE);
        trace.add(
                "new",
                TRANSIENT,
                entityManager.contains(note),
                null,
                "new LabNote(\"" + ORIGINAL_TITLE + "\") is transient: not in the persistence context and no id");

        entityManager.persist(note);
        trace.add(
                "persist",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "persist put the instance in the persistence context");

        entityManager.flush();
        trace.add(
                "flush",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "flush ran the INSERT: the row exists inside the uncommitted transaction");

        Long id = note.getId();
        LabNote detached = note;
        entityManager.detach(detached);
        trace.add(
                "detach",
                DETACHED,
                entityManager.contains(detached),
                detached.getId(),
                "detach removed the instance from the persistence context; it keeps its id and title");

        detached.setTitle(CHANGED_TITLE);
        trace.add(
                "change",
                DETACHED,
                entityManager.contains(detached),
                detached.getId(),
                "setTitle(\"" + CHANGED_TITLE
                        + "\") changed only the detached object, which Hibernate no longer tracks");

        entityManager.flush();
        trace.add(
                "flush",
                DETACHED,
                entityManager.contains(detached),
                detached.getId(),
                "flush wrote nothing for the detached object: its change is not in the database");

        entityManager.clear();
        trace.add(
                "clear",
                DETACHED,
                entityManager.contains(detached),
                detached.getId(),
                "clear emptied the persistence context; the detached object is unaffected");

        LabNote reloaded = entityManager.find(LabNote.class, id);
        trace.add(
                "find",
                MANAGED,
                reloaded != null && entityManager.contains(reloaded),
                reloaded == null ? null : reloaded.getId(),
                "find loaded the row again as a managed instance with title \""
                        + (reloaded == null ? null : reloaded.getTitle()) + "\"");
        String titleAfterDetachedChange = reloaded == null ? null : reloaded.getTitle();

        LabNote merged = entityManager.merge(detached);
        boolean differentObject = merged != detached;
        boolean containsMerged = entityManager.contains(merged);
        boolean containsDetached = entityManager.contains(detached);
        trace.add(
                "merge",
                MANAGED,
                containsMerged,
                merged.getId(),
                "merge copied the detached state into a managed instance and returned it; the detached object stays detached");

        entityManager.flush();
        trace.add(
                "flush",
                MANAGED,
                entityManager.contains(merged),
                merged.getId(),
                "flush ran the UPDATE for the merged managed instance and raised its version to "
                        + merged.getVersion());

        entityManager.clear();
        trace.add(
                "clear",
                DETACHED,
                entityManager.contains(merged),
                merged.getId(),
                "clear detached the merged instance after the UPDATE was flushed");

        LabNote afterMerge = entityManager.find(LabNote.class, id);
        trace.add(
                "find",
                MANAGED,
                afterMerge != null && entityManager.contains(afterMerge),
                afterMerge == null ? null : afterMerge.getId(),
                "find loaded the updated row with title \"" + (afterMerge == null ? null : afterMerge.getTitle())
                        + "\"");
        String titleAfterMerge = afterMerge == null ? null : afterMerge.getTitle();

        List<Calculation> calculations = List.of(
                text("title after flush with detached change", titleAfterDetachedChange, ORIGINAL_TITLE),
                bool("merge returned a different object", differentObject, true),
                bool("persistence context contains merge result", containsMerged, true),
                bool("persistence context contains detached instance", containsDetached, false),
                text("title after merge flush and clear", titleAfterMerge, CHANGED_TITLE));
        status.setRollbackOnly();
        return new Observed(trace.steps(), calculations);
    }

    /** Experiment 3: dirty checking flushes a change on a managed entity without any save() call. */
    private Observed dirtyChecking(TransactionStatus status) {
        LifecycleTrace trace = new LifecycleTrace();
        LabNote note = new LabNote(ORIGINAL_TITLE);
        trace.add(
                "new",
                TRANSIENT,
                entityManager.contains(note),
                null,
                "new LabNote(\"" + ORIGINAL_TITLE + "\") is transient: not in the persistence context and no id");

        entityManager.persist(note);
        trace.add(
                "persist",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "persist put the instance in the persistence context");

        entityManager.flush();
        trace.add(
                "flush",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "flush ran the INSERT with version " + note.getVersion());
        Long versionAfterInsert = note.getVersion();

        note.setTitle(CHANGED_TITLE);
        trace.add(
                "change",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "setTitle(\"" + CHANGED_TITLE + "\") changed a managed entity; no save() was called");

        entityManager.flush();
        trace.add(
                "flush",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "dirty checking detected the change and flush ran the UPDATE with version " + note.getVersion());
        Long versionAfterUpdate = note.getVersion();
        String titleAfterUpdate = note.getTitle();

        List<Calculation> calculations = List.of(
                number("version after persist and flush", versionAfterInsert, 0L),
                number("version after managed change flush", versionAfterUpdate, 1L),
                text("title after managed change flush", titleAfterUpdate, CHANGED_TITLE));
        status.setRollbackOnly();
        return new Observed(trace.steps(), calculations);
    }

    /** Experiment 4: remove takes the entity out of the persistence context and flush deletes its row. */
    private Observed remove(TransactionStatus status) {
        LifecycleTrace trace = new LifecycleTrace();
        LabNote note = new LabNote(ORIGINAL_TITLE);
        trace.add(
                "new",
                TRANSIENT,
                entityManager.contains(note),
                null,
                "new LabNote(\"" + ORIGINAL_TITLE + "\") is transient: not in the persistence context and no id");

        entityManager.persist(note);
        trace.add(
                "persist",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "persist put the instance in the persistence context");

        entityManager.flush();
        trace.add(
                "flush",
                MANAGED,
                entityManager.contains(note),
                note.getId(),
                "flush ran the INSERT: the row exists inside the uncommitted transaction");

        Long id = note.getId();
        entityManager.remove(note);
        boolean containsAfterRemove = entityManager.contains(note);
        trace.add(
                "remove",
                REMOVED,
                containsAfterRemove,
                note.getId(),
                "remove scheduled the instance for deletion; it is no longer managed");

        entityManager.flush();
        boolean containsAfterFlush = entityManager.contains(note);
        trace.add("flush", REMOVED, containsAfterFlush, note.getId(), "flush ran the DELETE for the removed entity");

        LabNote found = entityManager.find(LabNote.class, id);
        trace.add(
                "find",
                REMOVED,
                found != null && entityManager.contains(found),
                found == null ? null : found.getId(),
                "find by id returned " + (found == null ? "null: the row is gone" : "the entity again"));

        List<Calculation> calculations = List.of(
                bool("contains after remove", containsAfterRemove, false),
                bool("find after flush returned null", found == null, true));
        status.setRollbackOnly();
        return new Observed(trace.steps(), calculations);
    }

    private static String methodName(EntityLifecycleLabExperiment experiment) {
        return switch (experiment) {
            case PERSIST_FLUSH -> "persistFlush";
            case DETACH_MERGE -> "detachMerge";
            case DIRTY_CHECKING -> "dirtyChecking";
            case REMOVE -> "remove";
        };
    }

    private static Calculation text(String expression, Object value, Object expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "String", actual, wanted, actual.equals(wanted));
    }

    private static Calculation number(String expression, long value, long expected) {
        String actual = String.valueOf(value);
        String wanted = String.valueOf(expected);
        return new Calculation(expression, "Integer", actual, wanted, actual.equals(wanted));
    }

    private static Calculation bool(String expression, boolean value, boolean expected) {
        String text = String.valueOf(value);
        return new Calculation(
                expression, "Boolean", text, String.valueOf(expected), text.equals(String.valueOf(expected)));
    }

    private static Map<String, Object> asMap(Calculation calculation) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("expression", calculation.expression());
        map.put("type", calculation.type());
        map.put("value", calculation.value());
        map.put("expected", calculation.expected());
        map.put("exact", calculation.exact());
        return map;
    }

    private record Observed(List<LifecycleTrace.Step> steps, List<Calculation> calculations) {}
}
