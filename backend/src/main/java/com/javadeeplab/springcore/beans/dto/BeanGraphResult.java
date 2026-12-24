package com.javadeeplab.springcore.beans.dto;

import java.util.List;

/**
 * What one bean graph experiment observed in a real Spring context: the observed graph serialized into
 * {@code data.beanGraph} and the facts checked in {@code data.calculations}.
 *
 * @param experiment the URL slug of the experiment that ran
 * @param beanGraph the observed beans and the dependency edges between them
 * @param calculations the facts checked against the observed context
 */
public record BeanGraphResult(String experiment, BeanGraph beanGraph, List<Calculation> calculations) {

    /**
     * The observed bean dependency graph of one experiment, serialized into {@code data.beanGraph}.
     *
     * @param nodes the included beans, sorted by module then id
     * @param edges the dependencies between included beans, without duplicates or self-edges
     * @param nodeCount the number of nodes in this graph ({@code nodes.size()})
     * @param edgeCount the number of edges in this graph ({@code edges.size()})
     * @param truncated {@code true} when the context had more than the node cap and only the first nodes are shown
     */
    public record BeanGraph(
            List<BeanNode> nodes, List<BeanEdge> edges, int nodeCount, int edgeCount, boolean truncated) {}

    /**
     * One included bean.
     *
     * @param id the bean name in the context
     * @param label the simple class name of the bean's target class
     * @param type {@code CONTROLLER}, {@code SERVICE}, {@code REPOSITORY}, {@code CONFIGURATION} or {@code COMPONENT}
     * @param module the package after {@code com.javadeeplab.} without its trailing layer, e.g.
     *     {@code concurrency.race}
     * @param scope the bean definition's scope, {@code singleton} by default
     */
    public record BeanNode(String id, String label, String type, String module, String scope) {}

    /**
     * One dependency edge between two included beans.
     *
     * @param from the bean name that depends on {@code to}
     * @param to the bean name it depends on
     */
    public record BeanEdge(String from, String to) {}

    /**
     * One expression and its observed value.
     *
     * @param expression the fact observed in the context
     * @param type the value's type: {@code Integer}, {@code Boolean} or {@code String}
     * @param value the observed value as text
     * @param expected the value the lab teaches
     * @param exact {@code value.equals(expected)}
     */
    public record Calculation(String expression, String type, String value, String expected, Boolean exact) {}
}
