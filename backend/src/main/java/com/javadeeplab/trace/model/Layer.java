package com.javadeeplab.trace.model;

/** Architectural layer an event belongs to. Drives the execution graph on the frontend. */
public enum Layer {
    /**
     * Servlet container internals before the filter chain (Tomcat connector, worker thread pool). The application
     * cannot observe these steps; events in this layer are always {@link ObservationType#SIMULATED}.
     */
    CONTAINER,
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
