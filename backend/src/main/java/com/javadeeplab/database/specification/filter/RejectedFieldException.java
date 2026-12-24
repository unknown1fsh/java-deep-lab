package com.javadeeplab.database.specification.filter;

/**
 * Thrown when a filter tree names a field that is not in the {@link FieldAllowlist}. It is raised while the
 * Specification or native SQL is built, before any query runs.
 */
public class RejectedFieldException extends RuntimeException {

    private final String field;

    public RejectedFieldException(String field, String message) {
        super(message);
        this.field = field;
    }

    /** The field name that was rejected. */
    public String field() {
        return field;
    }
}
