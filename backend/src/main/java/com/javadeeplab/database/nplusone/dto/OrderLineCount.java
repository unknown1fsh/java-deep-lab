package com.javadeeplab.database.nplusone.dto;

/**
 * Constructor-expression projection for the DTO experiment of the N+1 query lab (JPA-02): one row per order with the
 * number of its lines, filled by Hibernate straight from the JDBC result set without loading any entity.
 *
 * @param orderId the id of the order
 * @param lineCount the number of lines the order has ({@code count(l)} in JPQL returns a {@code Long})
 */
public record OrderLineCount(Long orderId, Long lineCount) {}
