package com.javadeeplab.database.fkindex.service;

import com.javadeeplab.database.fkindex.dto.FkIndexLabResult;
import com.javadeeplab.database.fkindex.model.FkIndexExperiment;

/**
 * NEW-04 (#142): shows that PostgreSQL does not index the child side of a foreign key by measuring the
 * {@code pg_stat_xact_user_tables} counters of {@code lab_fk_child} before and after deleting childless parents. Every
 * experiment runs on JDBC connections with {@code autoCommit(false)}, creates any index with a unique name inside the
 * transaction and always rolls the transaction back in a finally block, so no index ever survives the request.
 */
public interface FkIndexLabService {

    FkIndexLabResult run(FkIndexExperiment experiment);
}
