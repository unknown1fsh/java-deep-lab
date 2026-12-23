package com.javadeeplab.javacore.passbyvalue.dto;

import java.util.List;

/**
 * What the caller saw before and after the call.
 *
 * @param experiment the experiment's slug
 * @param before the caller's variables before the call
 * @param after the caller's variables after the call
 * @param callerChanged whether any caller variable now shows a different value
 */
public record PassByValueResult(
        String experiment, List<VariableView> before, List<VariableView> after, boolean callerChanged) {

    /**
     * One variable: its name, the identity of the object it refers to and that object's value.
     *
     * @param name variable name
     * @param ref {@code System.identityHashCode} of the referenced object, in hex
     * @param value the object's label
     */
    public record VariableView(String name, String ref, String value) {}
}
