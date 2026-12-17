package com.javadeeplab.ecommerce.product.dto.response;

import java.math.BigDecimal;
import java.time.Instant;

import com.javadeeplab.ecommerce.product.enums.ProductStatus;

public record ProductResponse(
        Long id,
        String sku,
        String name,
        String description,
        BigDecimal price,
        String currency,
        int stockQuantity,
        ProductStatus status,
        CategorySummary category,
        Long version,
        Instant createdAt,
        String createdBy,
        Instant updatedAt,
        String updatedBy) {
}
