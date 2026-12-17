package com.javadeeplab.trace.model;

/**
 * How we know that an event happened. These must never be mixed up (ADR-004).
 */
public enum ObservationType {
    /** Captured from a real runtime hook (filter, interceptor, proxy, listener, JDBC). */
    OBSERVED,
    /** Not hooked directly, but logically certain from observed facts (e.g. validation passed because the method was entered). */
    INFERRED,
    /** Educational simulation; did not happen in this JVM as shown. */
    SIMULATED
}
