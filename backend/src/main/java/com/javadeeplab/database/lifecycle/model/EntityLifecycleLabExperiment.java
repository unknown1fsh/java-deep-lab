package com.javadeeplab.database.lifecycle.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the JPA entity lifecycle lab, by URL slug. */
public enum EntityLifecycleLabExperiment {
    /** OBSERVED: a new LabNote is transient, persist makes it managed and flush assigns its generated id. */
    PERSIST_FLUSH("persist-flush"),
    /** BREAK + FIX: a change on a detached entity is lost on flush; merge returns a different managed instance. */
    DETACH_MERGE("detach-merge"),
    /** OBSERVED: changing a managed entity is flushed without save(): dirty checking increments @Version. */
    DIRTY_CHECKING("dirty-checking"),
    /** OBSERVED: remove() takes the entity out of the persistence context and flush deletes its row. */
    REMOVE("remove");

    private final String slug;

    EntityLifecycleLabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static EntityLifecycleLabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Entity lifecycle experiment", slug));
    }
}
