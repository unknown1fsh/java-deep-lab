package com.javadeeplab.database.specification.filter;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Renders a filter tree to a parameterized native SQL {@code WHERE} clause using only allowlisted columns. Values are
 * never concatenated into the SQL string: every compare becomes a {@code ?} placeholder and its value is added to the
 * parameter list in the same order, so the caller can bind it through JDBC.
 */
public final class NativeSqlRenderer {

    private final FieldAllowlist allowlist;

    public NativeSqlRenderer(FieldAllowlist allowlist) {
        this.allowlist = Objects.requireNonNull(allowlist, "allowlist");
    }

    /** The rendered predicate with placeholders and the values to bind, in order. */
    public NativePredicate render(FilterNode node) {
        Objects.requireNonNull(node, "node");
        List<Object> parameters = new ArrayList<>();
        String where = render(node, parameters);
        return new NativePredicate(where, List.copyOf(parameters));
    }

    private String render(FilterNode node, List<Object> parameters) {
        return switch (node) {
            case FilterNode.And and -> "(" + join(and.children(), " AND ", parameters) + ")";
            case FilterNode.Or or -> "(" + join(or.children(), " OR ", parameters) + ")";
            case FilterNode.Not not -> "NOT (" + render(not.child(), parameters) + ")";
            case FilterNode.Compare compare -> {
                String column = allowlist.entityPath(compare.field());
                parameters.add(compare.value());
                yield column + " " + compare.op().symbol() + " ?";
            }
        };
    }

    private String join(List<FilterNode> children, String operator, List<Object> parameters) {
        return children.stream().map(child -> render(child, parameters)).collect(Collectors.joining(operator));
    }

    /** A parameterized WHERE clause and its bound parameters. */
    public record NativePredicate(String where, List<Object> parameters) {}
}
