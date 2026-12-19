package com.javadeeplab.trace.instrumentation;

import java.util.LinkedHashMap;
import java.util.Map;

import org.hibernate.engine.spi.SessionFactoryImplementor;
import org.hibernate.event.service.spi.EventListenerRegistry;
import org.hibernate.event.spi.FlushEvent;
import org.hibernate.event.spi.FlushEventListener;
import org.hibernate.event.spi.PostDeleteEvent;
import org.hibernate.event.spi.PostDeleteEventListener;
import org.hibernate.event.spi.PostInsertEvent;
import org.hibernate.event.spi.PostInsertEventListener;
import org.hibernate.event.spi.PostUpdateEvent;
import org.hibernate.event.spi.PostUpdateEventListener;
import org.hibernate.persister.entity.EntityPersister;
import org.springframework.stereotype.Component;

import com.javadeeplab.trace.model.EventType;
import com.javadeeplab.trace.model.Layer;
import com.javadeeplab.trace.model.TraceStatus;
import com.javadeeplab.trace.service.TraceRecorder;

import jakarta.annotation.PostConstruct;
import jakarta.persistence.EntityManagerFactory;

/**
 * Hibernate's own event system: what the persistence context actually did (insert/update/delete after the SQL
 * executed, and flushes). For updates we also get Hibernate's dirty-checking result: which properties changed and
 * their before/after values — the Data Inspector panel is built from this.
 */
@Component
public class HibernateEntityEventListener
        implements PostInsertEventListener, PostUpdateEventListener, PostDeleteEventListener, FlushEventListener {

    private final TraceRecorder recorder;
    private final EntityManagerFactory entityManagerFactory;

    public HibernateEntityEventListener(TraceRecorder recorder, EntityManagerFactory entityManagerFactory) {
        this.recorder = recorder;
        this.entityManagerFactory = entityManagerFactory;
    }

    @PostConstruct
    void register() {
        EventListenerRegistry registry = entityManagerFactory
                .unwrap(SessionFactoryImplementor.class)
                .getServiceRegistry()
                .getService(EventListenerRegistry.class);
        registry.appendListeners(org.hibernate.event.spi.EventType.POST_INSERT, this);
        registry.appendListeners(org.hibernate.event.spi.EventType.POST_UPDATE, this);
        registry.appendListeners(org.hibernate.event.spi.EventType.POST_DELETE, this);
        registry.appendListeners(org.hibernate.event.spi.EventType.FLUSH, this);
    }

    @Override
    public void onPostInsert(PostInsertEvent event) {
        if (!recorder.isActive()) {
            return;
        }
        Map<String, Object> after = state(event.getPersister(), event.getState());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entity", entityName(event.getPersister()));
        data.put("id", event.getId());
        data.put("entityState", "MANAGED");
        data.put("after", after);
        recorder.record(TraceRecorder.event(
                        EventType.ENTITY_EVENT,
                        Layer.HIBERNATE,
                        "PostInsert " + entityName(event.getPersister()) + "#" + event.getId())
                .status(TraceStatus.SUCCESS)
                .className(event.getEntity().getClass().getName())
                .methodName("persist")
                .data(data)
                .explanation(
                        "Entity veritabanına eklendi ve persistence context'te MANAGED durumda. "
                                + "Bu transaction içinde aynı id ile yapılan find() SQL çalıştırmadan buradan döner (1st level cache).")
                .educationalNote("Transient → Managed geçişi persist() ile olur."));
    }

    @Override
    public void onPostUpdate(PostUpdateEvent event) {
        if (!recorder.isActive()) {
            return;
        }
        String[] names = event.getPersister().getPropertyNames();
        Map<String, Object> before = new LinkedHashMap<>();
        Map<String, Object> after = new LinkedHashMap<>();
        Map<String, Object> changed = new LinkedHashMap<>();
        int[] dirty = event.getDirtyProperties();
        if (dirty != null) {
            for (int index : dirty) {
                String name = names[index];
                Object oldValue = event.getOldState() == null ? null : simple(event.getOldState()[index]);
                Object newValue = simple(event.getState()[index]);
                changed.put(name, Map.of("before", String.valueOf(oldValue), "after", String.valueOf(newValue)));
            }
        }
        if (event.getOldState() != null) {
            before.putAll(state(event.getPersister(), event.getOldState()));
        }
        after.putAll(state(event.getPersister(), event.getState()));
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entity", entityName(event.getPersister()));
        data.put("id", event.getId());
        data.put("entityState", "MANAGED");
        data.put("dirtyProperties", changed.keySet());
        data.put("changes", recorder.sanitizer().maskMap(changed));
        data.put("before", before);
        data.put("after", after);
        recorder.record(
                TraceRecorder.event(
                                EventType.ENTITY_EVENT,
                                Layer.HIBERNATE,
                                "PostUpdate " + entityName(event.getPersister()) + "#" + event.getId() + " dirty="
                                        + changed.keySet())
                        .status(TraceStatus.SUCCESS)
                        .className(event.getEntity().getClass().getName())
                        .methodName("flush")
                        .data(data)
                        .explanation(
                                "Dirty checking: Hibernate flush anında entity'nin snapshot'ını mevcut değerlerle karşılaştırdı "
                                        + "ve değişen alanlar için UPDATE çalıştırdı: " + changed.keySet())
                        .educationalNote(
                                "@DynamicUpdate yoksa Hibernate sadece değişen alanları değil TÜM kolonları UPDATE eder "
                                        + "(SQL console'da kontrol et). Bu, prepared statement cache'i için bilinçli bir tercihtir."));
    }

    @Override
    public void onPostDelete(PostDeleteEvent event) {
        if (!recorder.isActive()) {
            return;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("entity", entityName(event.getPersister()));
        data.put("id", event.getId());
        data.put("entityState", "REMOVED");
        data.put(
                "before",
                event.getDeletedState() == null ? Map.of() : state(event.getPersister(), event.getDeletedState()));
        recorder.record(TraceRecorder.event(
                        EventType.ENTITY_EVENT,
                        Layer.HIBERNATE,
                        "PostDelete " + entityName(event.getPersister()) + "#" + event.getId())
                .status(TraceStatus.SUCCESS)
                .className(event.getEntity().getClass().getName())
                .methodName("remove")
                .data(data)
                .explanation("Entity silindi (REMOVED). DELETE SQL'i flush anında çalıştı."));
    }

    @Override
    public void onFlush(FlushEvent event) {
        if (!recorder.isActive()) {
            return;
        }
        int managed = event.getSession().getPersistenceContextInternal().getNumberOfManagedEntities();
        recorder.record(
                TraceRecorder.event(EventType.ENTITY_EVENT, Layer.HIBERNATE, "Flush (" + managed + " managed entities)")
                        .status(TraceStatus.INFO)
                        .className("org.hibernate.internal.SessionImpl")
                        .methodName("flush")
                        .data(Map.of(
                                "managedEntities",
                                managed,
                                "entityUpdates",
                                event.getNumberOfEntitiesProcessed(),
                                "collectionUpdates",
                                event.getNumberOfCollectionsProcessed()))
                        .explanation("Hibernate persistence context'i veritabanıyla senkronize etti (flush). "
                                + "İşlenen entity sayısı: " + event.getNumberOfEntitiesProcessed())
                        .educationalNote("Flush ≠ commit. Flush SQL'i gönderir; commit transaction'ı kalıcı yapar. "
                                + "Flush'tan sonra rollback hâlâ mümkündür."));
    }

    @Override
    public boolean requiresPostCommitHandling(EntityPersister persister) {
        return false;
    }

    private Map<String, Object> state(EntityPersister persister, Object[] values) {
        Map<String, Object> result = new LinkedHashMap<>();
        String[] names = persister.getPropertyNames();
        for (int i = 0; i < names.length && i < values.length; i++) {
            result.put(names[i], simple(values[i]));
        }
        return recorder.sanitizer().maskMap(result);
    }

    /** Associations are shown by id only — touching them could initialize a lazy proxy. */
    private static Object simple(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof CharSequence
                || value instanceof Number
                || value instanceof Boolean
                || value instanceof Enum<?>
                || value instanceof java.time.temporal.Temporal) {
            return value.toString();
        }
        try {
            Object id = value.getClass().getMethod("getId").invoke(value);
            return value.getClass().getSimpleName().replaceAll("\\$HibernateProxy.*", "") + "#" + id;
        } catch (ReflectiveOperationException | RuntimeException ex) {
            return value.getClass().getSimpleName();
        }
    }

    private static String entityName(EntityPersister persister) {
        String name = persister.getEntityName();
        return name.substring(name.lastIndexOf('.') + 1);
    }
}
