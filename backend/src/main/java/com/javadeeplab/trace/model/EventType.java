package com.javadeeplab.trace.model;

/** What kind of runtime step a {@link TraceEvent} describes. */
public enum EventType {
    HTTP_REQUEST,
    SECURITY,
    HANDLER,
    BODY_READ,
    VALIDATION,
    METHOD_ENTER,
    METHOD_EXIT,
    TX_BEGIN,
    TX_COMMIT,
    TX_ROLLBACK,
    SQL,
    JDBC,
    ENTITY_EVENT,
    SERIALIZATION,
    EXCEPTION,
    HTTP_RESPONSE,
    NOTE
}
