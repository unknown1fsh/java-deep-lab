package com.javadeeplab.database.specification.filter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.data.jpa.domain.Specification;

import com.javadeeplab.database.specification.entity.LabSpecProduct;

import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Path;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;

class SpecificationBuilderTest {

    private final FieldAllowlist allowlist = new FieldAllowlist();
    private final SpecificationBuilder builder = new SpecificationBuilder(allowlist);

    @Test
    @Timeout(5)
    void rendersAndOrNotAndLikeAsReadableText() {
        FilterNode tree = new FilterNode.And(List.of(
                new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                new FilterNode.Or(List.of(
                        new FilterNode.Compare("price", Operator.LT, new BigDecimal("10")),
                        new FilterNode.Compare("name", Operator.LIKE, "%Java%")))));

        assertThat(FilterRenderer.render(tree)).isEqualTo("AND(category = BOOKS, OR(price < 10, name LIKE %Java%))");
        assertThat(FilterRenderer.render(new FilterNode.Not(new FilterNode.Compare("stock", Operator.GT, 0))))
                .isEqualTo("NOT(stock > 0)");
        assertThat(FilterRenderer.render(new FilterNode.Compare("price", Operator.GTE, new BigDecimal("30.00"))))
                .isEqualTo("price >= 30.00");
    }

    @Test
    @Timeout(5)
    void rejectsInternalCostBeforeAnySpecificationOrQueryIsBuilt() {
        FilterNode topLevel = new FilterNode.And(List.of(
                new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                new FilterNode.Compare("internalCost", Operator.LT, new BigDecimal("25.00"))));

        assertThatThrownBy(() -> builder.build(topLevel))
                .isInstanceOf(RejectedFieldException.class)
                .hasMessageContaining("internalCost")
                .satisfies(exception ->
                        assertThat(((RejectedFieldException) exception).field()).isEqualTo("internalCost"));

        FilterNode nested = new FilterNode.Or(List.of(
                new FilterNode.Compare("name", Operator.LIKE, "%Java%"),
                new FilterNode.Not(new FilterNode.Compare("internalCost", Operator.GT, 10))));
        assertThatThrownBy(() -> builder.build(nested)).isInstanceOf(RejectedFieldException.class);
    }

    @Test
    @Timeout(5)
    @SuppressWarnings({"unchecked", "rawtypes"})
    void buildsASpecificationRecursivelyWithAllowlistedPathsAndBoundValues() {
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Root<LabSpecProduct> root = mock(Root.class);
        Path path = mock(Path.class);
        Predicate predicate = mock(Predicate.class);
        when(root.get(anyString())).thenReturn(path);
        when(path.as(String.class)).thenReturn(path);
        when(cb.and(any(Predicate[].class))).thenReturn(predicate);
        when(cb.or(any(Predicate[].class))).thenReturn(predicate);
        when(cb.not(any(Predicate.class))).thenReturn(predicate);
        when(cb.equal(any(Expression.class), any())).thenReturn(predicate);
        when(cb.lessThan(any(Expression.class), any(Comparable.class))).thenReturn(predicate);
        when(cb.greaterThan(any(Expression.class), any(Comparable.class))).thenReturn(predicate);
        when(cb.greaterThanOrEqualTo(any(Expression.class), any(Comparable.class)))
                .thenReturn(predicate);
        when(cb.lessThanOrEqualTo(any(Expression.class), any(Comparable.class))).thenReturn(predicate);
        when(cb.like(any(Expression.class), anyString())).thenReturn(predicate);

        FilterNode tree = new FilterNode.And(List.of(
                new FilterNode.Or(List.of(
                        new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                        new FilterNode.Compare("price", Operator.LT, new BigDecimal("15.00")))),
                new FilterNode.Not(new FilterNode.Compare("name", Operator.LIKE, "%Java%")),
                new FilterNode.Compare("stock", Operator.GTE, 1)));
        Specification<LabSpecProduct> specification = builder.build(tree);

        Predicate result = specification.toPredicate(root, mock(CriteriaQuery.class), cb);

        assertThat(result).isSameAs(predicate);
        verify(root).get("category");
        verify(root).get("price");
        verify(root).get("name");
        verify(root).get("stock");
        verify(root, never()).get("internalCost");
        verify(cb).equal(path, "BOOKS");
        verify(cb).lessThan(path, new BigDecimal("15.00"));
        verify(cb).like(path, "%Java%");
        verify(cb).greaterThanOrEqualTo(path, 1);
        verify(cb).not(predicate);
        verify(cb).or(any(Predicate[].class));
        verify(cb).and(any(Predicate[].class));
    }

    @Test
    @Timeout(5)
    @SuppressWarnings({"unchecked", "rawtypes"})
    void buildsGtAndLtePredicates() {
        CriteriaBuilder cb = mock(CriteriaBuilder.class);
        Root<LabSpecProduct> root = mock(Root.class);
        Path path = mock(Path.class);
        Predicate predicate = mock(Predicate.class);
        when(root.get(anyString())).thenReturn(path);
        when(cb.greaterThan(any(Expression.class), any(Comparable.class))).thenReturn(predicate);
        when(cb.lessThanOrEqualTo(any(Expression.class), any(Comparable.class))).thenReturn(predicate);

        builder.build(new FilterNode.Compare("stock", Operator.GT, 5)).toPredicate(root, mock(CriteriaQuery.class), cb);
        builder.build(new FilterNode.Compare("price", Operator.LTE, new BigDecimal("50.00")))
                .toPredicate(root, mock(CriteriaQuery.class), cb);

        verify(cb).greaterThan(path, 5);
        verify(cb).lessThanOrEqualTo(path, new BigDecimal("50.00"));
    }

    @Test
    @Timeout(5)
    void nativeSqlRendererUsesPlaceholdersAndOnlyAllowlistedColumns() {
        NativeSqlRenderer renderer = new NativeSqlRenderer(allowlist);
        FilterNode tree = new FilterNode.And(List.of(
                new FilterNode.Or(List.of(
                        new FilterNode.Compare("category", Operator.EQ, "BOOKS"),
                        new FilterNode.Compare("price", Operator.LT, new BigDecimal("15.00")))),
                new FilterNode.Not(new FilterNode.Compare("name", Operator.LIKE, "%Java%"))));

        NativeSqlRenderer.NativePredicate predicate = renderer.render(tree);

        assertThat(predicate.where())
                .isEqualTo("((category = ? OR price < ?) AND NOT (name LIKE ?))")
                .doesNotContain("BOOKS")
                .doesNotContain("Java")
                .doesNotContain("15.00");
        assertThat(predicate.parameters()).containsExactly("BOOKS", new BigDecimal("15.00"), "%Java%");
        assertThat(renderer.render(new FilterNode.Compare("stock", Operator.EQ, 0))
                        .where())
                .isEqualTo("stock = ?");
    }

    @Test
    @Timeout(5)
    void nativeSqlRendererRejectsInternalCost() {
        NativeSqlRenderer renderer = new NativeSqlRenderer(allowlist);
        assertThatThrownBy(() -> renderer.render(new FilterNode.Compare("internalCost", Operator.LT, 25)))
                .isInstanceOf(RejectedFieldException.class)
                .hasMessageContaining("internalCost");
    }

    @Test
    @Timeout(5)
    void filterNodesRejectMissingParts() {
        assertThatThrownBy(() -> new FilterNode.And(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FilterNode.Or(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FilterNode.Compare("price", Operator.LT, null))
                .isInstanceOf(NullPointerException.class);
    }
}
