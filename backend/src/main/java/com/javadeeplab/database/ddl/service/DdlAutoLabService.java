package com.javadeeplab.database.ddl.service;

import com.javadeeplab.database.ddl.dto.DdlAutoLabResult;
import com.javadeeplab.database.ddl.model.DdlAutoExperiment;

/**
 * NEW-03 (#140): runs the four ddl-auto experiments on the read-only V14 table {@code lab_ddl_customer} with the
 * application's own {@code spring.jpa.hibernate.ddl-auto: validate} and Flyway untouched. Hibernate update DDL is only
 * generated as a script; the single experiment that applies DDL does so inside one transaction that always rolls back.
 */
public interface DdlAutoLabService {

    DdlAutoLabResult run(DdlAutoExperiment experiment);
}
