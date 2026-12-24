package com.javadeeplab.database.specification.filter;

import java.util.Objects;

import org.springframework.data.jpa.domain.Specification;

import com.javadeeplab.database.specification.entity.LabSpecProduct;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

/**
 * Turns a filter tree into a Spring Data JPA {@link Specification} recursively. Every field is first resolved through
 * the {@link FieldAllowlist}, so a forbidden field such as {@code internalCost} throws
 * {@link RejectedFieldException} from {@link #build(FilterNode)} before any query runs. The Specification itself
 * builds JPA Criteria predicates with bound parameters, never SQL text.
 */
public final class SpecificationBuilder {

    private final FieldAllowlist allowlist;

    public SpecificationBuilder(FieldAllowlist allowlist) {
        this.allowlist = Objects.requireNonNull(allowlist, "allowlist");
    }

    /** Validates every field of the tree and returns the Specification that runs it. */
    public Specification<LabSpecProduct> build(FilterNode node) {
        Objects.requireNonNull(node, "node");
        validate(node);
        return (root, query, cb) -> predicate(node, root, cb);
    }

    private void validate(FilterNode node) {
        switch (node) {
            case FilterNode.And and -> and.children().forEach(this::validate);
            case FilterNode.Or or -> or.children().forEach(this::validate);
            case FilterNode.Not not -> validate(not.child());
            case FilterNode.Compare compare -> allowlist.entityPath(compare.field());
        }
    }

    private Predicate predicate(FilterNode node, Root<LabSpecProduct> root, CriteriaBuilder cb) {
        return switch (node) {
            case FilterNode.And and ->
                cb.and(and.children().stream()
                        .map(child -> predicate(child, root, cb))
                        .toArray(Predicate[]::new));
            case FilterNode.Or or ->
                cb.or(or.children().stream()
                        .map(child -> predicate(child, root, cb))
                        .toArray(Predicate[]::new));
            case FilterNode.Not not -> cb.not(predicate(not.child(), root, cb));
            case FilterNode.Compare compare -> compare(compare, root, cb);
        };
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Predicate compare(FilterNode.Compare compare, Root<LabSpecProduct> root, CriteriaBuilder cb) {
        Path path = root.get(allowlist.entityPath(compare.field()));
        Object value = compare.value();
        return switch (compare.op()) {
            case EQ -> cb.equal(path, value);
            case GT -> cb.greaterThan(path, (Comparable) value);
            case GTE -> cb.greaterThanOrEqualTo(path, (Comparable) value);
            case LT -> cb.lessThan(path, (Comparable) value);
            case LTE -> cb.lessThanOrEqualTo(path, (Comparable) value);
            case LIKE -> cb.like(path.as(String.class), value.toString());
        };
    }
}
