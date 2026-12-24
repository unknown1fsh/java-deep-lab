package com.javadeeplab.springcore.aop.dto;

import java.util.List;

/**
 * What one self-invocation experiment observed in a fresh child context: the call steps recorded in real order in
 * {@code data.calls} and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param calls the observed steps between the caller, the proxy, the advice, the target and the transaction manager
 * @param calculations the facts checked against the observed calls
 */
public record SelfInvocationResult(String experiment, List<CallStep> calls, List<Calculation> calculations) {

    /**
     * One step in the observed call flow.
     *
     * @param seq the 1-based position of this step in the observed call order
     * @param from the participant that made the call: {@code caller}, {@code proxy}, {@code advice},
     *     {@code target.outer}, {@code target.inner} or {@code txManager}
     * @param to the participant that received the call
     * @param note what happened at this step
     */
    public record CallStep(int seq, String from, String to, String note) {}

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed in the child context
     * @param type the value's type: {@code Integer} or {@code Boolean}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
