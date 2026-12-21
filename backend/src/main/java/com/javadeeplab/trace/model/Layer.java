package com.javadeeplab.trace.model;

/** Architectural layer an event belongs to. Drives the execution graph on the frontend. */
public enum Layer {
    SERVLET,
    SECURITY,
    DISPATCHER,
    CONTROLLER,
    VALIDATION,
    MAPPER,
    SERVICE,
    TRANSACTION,
    REPOSITORY,
    HIBERNATE,
    JDBC,
    POOL,
    DATABASE,
    SERIALIZATION
}
