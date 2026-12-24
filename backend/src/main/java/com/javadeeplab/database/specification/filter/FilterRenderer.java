package com.javadeeplab.database.specification.filter;

import java.math.BigDecimal;
import java.util.List;
import java.util.stream.Collectors;

/** Prints a filter tree as a readable string such as {@code AND(category = BOOKS, OR(price < 10, name LIKE %Java%))}. */
public final class FilterRenderer {

    private FilterRenderer() {}

    public static String render(FilterNode node) {
        return switch (node) {
            case FilterNode.And and -> format("AND", and.children());
            case FilterNode.Or or -> format("OR", or.children());
            case FilterNode.Not not -> "NOT(" + render(not.child()) + ")";
            case FilterNode.Compare compare ->
                compare.field() + " " + compare.op().symbol() + " " + value(compare.value());
        };
    }

    private static String format(String operator, List<FilterNode> children) {
        return operator + "(" + children.stream().map(FilterRenderer::render).collect(Collectors.joining(", ")) + ")";
    }

    private static String value(Object value) {
        return value instanceof BigDecimal decimal ? decimal.toPlainString() : String.valueOf(value);
    }
}
