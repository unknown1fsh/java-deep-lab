package com.javadeeplab.ecommerce.product.dto.request;

import java.math.BigDecimal;

import com.javadeeplab.ecommerce.product.enums.ProductStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * PATCH (merge-patch semantics): only non-null fields are applied. Constraints still apply when a field is present.
 * Limitation (taught in the lab): with plain records "absent" and "explicit null" cannot be distinguished, so a
 * field cannot be cleared to null via PATCH. JsonNullable / JSON Merge Patch documents solve that.
 */
public record PatchProductRequest(
        @Size(min = 1, max = 200) String name,
        @Size(max = 2000) String description,

        @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal price,

        @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO-4217 code") String currency,

        @PositiveOrZero Integer stockQuantity,
        Long categoryId,
        ProductStatus status,

        @Schema(description = "GET ile okunan version değeri", example = "0") @NotNull Long version) {}
