package com.javadeeplab.database.lifecycle.service;

import com.javadeeplab.database.lifecycle.dto.EntityLifecycleLabResult;
import com.javadeeplab.database.lifecycle.model.EntityLifecycleLabExperiment;

/**
 * JPA-01 (#114): runs the four entity lifecycle experiments with the application's real {@code EntityManager} on
 * PostgreSQL so transient, managed, detached and removed states, dirty checking and merge are observed instead of
 * simulated. Each experiment runs inside a transaction that is marked rollback-only, so no row is left behind.
 */
public interface EntityLifecycleLabService {

    EntityLifecycleLabResult run(EntityLifecycleLabExperiment experiment);
}
