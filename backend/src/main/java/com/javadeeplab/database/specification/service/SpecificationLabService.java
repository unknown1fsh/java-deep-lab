package com.javadeeplab.database.specification.service;

import com.javadeeplab.database.specification.dto.SpecificationLabResult;
import com.javadeeplab.database.specification.model.SpecificationLabExperiment;

/**
 * SPEC-01 (#118): runs the five Dynamic Query Builder experiments against the application's real Spring Data JPA
 * Specification support on PostgreSQL inside a read-only transaction. A filter tree passes the field allowlist, becomes
 * a Specification and runs; a forbidden field is rejected before any SQL; Page versus Slice and the PostgreSQL EXPLAIN
 * plan show what the same filter costs.
 */
public interface SpecificationLabService {

    SpecificationLabResult run(SpecificationLabExperiment experiment);
}
