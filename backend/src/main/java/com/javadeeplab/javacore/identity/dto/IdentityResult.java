package com.javadeeplab.javacore.identity.dto;

/**
 * What the JVM answered for one experiment.
 *
 * @param sameReference the result of {@code left == right}
 * @param equal the result of {@code left.equals(right)}
 */
public record IdentityResult(String experiment, Operand left, Operand right, boolean sameReference, boolean equal) {

    /**
     * One side of the comparison.
     *
     * @param expression the Java expression that produced the value
     * @param ref the object's identity hash in hex
     */
    public record Operand(String name, String expression, String type, String value, String ref) {}
}
