package com.javadeeplab.database.specification.filter;

import java.util.List;
import java.util.Objects;

/**
 * Immutable filter tree a dynamic query is built from. The sealed hierarchy allows AND, OR and NOT to nest freely
 * around leaves that compare one field with one value. The field is a public field name resolved through
 * {@link FieldAllowlist} before any Specification or SQL is built.
 */
public sealed interface FilterNode permits FilterNode.And, FilterNode.Or, FilterNode.Not, FilterNode.Compare {

    /** Every child must match. */
    record And(List<FilterNode> children) implements FilterNode {
        public And {
            Objects.requireNonNull(children, "children");
            children = List.copyOf(children);
            if (children.isEmpty()) {
                throw new IllegalArgumentException("AND needs at least one child");
            }
        }
    }

    /** At least one child must match. */
    record Or(List<FilterNode> children) implements FilterNode {
        public Or {
            Objects.requireNonNull(children, "children");
            children = List.copyOf(children);
            if (children.isEmpty()) {
                throw new IllegalArgumentException("OR needs at least one child");
            }
        }
    }

    /** The child must not match. */
    record Not(FilterNode child) implements FilterNode {
        public Not {
            Objects.requireNonNull(child, "child");
        }
    }

    /** One comparison of an allowlisted field against a value. */
    record Compare(String field, Operator op, Object value) implements FilterNode {
        public Compare {
            Objects.requireNonNull(field, "field");
            Objects.requireNonNull(op, "op");
            Objects.requireNonNull(value, "value");
        }
    }
}
