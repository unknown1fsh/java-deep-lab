package com.javadeeplab.database.nplusone.service;

import com.javadeeplab.database.nplusone.dto.NPlusOneLabResult;
import com.javadeeplab.database.nplusone.model.NPlusOneLabExperiment;

/**
 * JPA-02 (#116): runs the five N+1 query experiments against the application's real Hibernate session on PostgreSQL
 * inside a read-only transaction and reports how many SQL statements each strategy really executed. The naive loop
 * runs 1 + 100 statements; JOIN FETCH, @EntityGraph, batch fetching and a DTO projection each fix it.
 */
public interface NPlusOneLabService {

    NPlusOneLabResult run(NPlusOneLabExperiment experiment);
}
