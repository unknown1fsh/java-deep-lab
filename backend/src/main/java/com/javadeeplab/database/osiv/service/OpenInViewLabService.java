package com.javadeeplab.database.osiv.service;

import com.javadeeplab.database.osiv.dto.OpenInViewLabResult;
import com.javadeeplab.database.osiv.model.OpenInViewExperiment;

/**
 * NEW-02 (#138): runs the four open-in-view experiments on the reused read-only JPA-02 tables {@code lab_n1_order} and
 * {@code lab_n1_order_line} with the application's own {@code spring.jpa.open-in-view: false}. The "on" cases wrap the
 * experiment in Spring's real {@code OpenEntityManagerInViewInterceptor} called programmatically, so the difference
 * between a lazy collection touched after the transaction ended and a fetch plan that loads it inside the service is
 * observed on PostgreSQL with the SQL of the service and view phases counted separately.
 */
public interface OpenInViewLabService {

    OpenInViewLabResult run(OpenInViewExperiment experiment);
}
