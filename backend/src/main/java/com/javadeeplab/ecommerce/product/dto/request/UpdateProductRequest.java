package com.javadeeplab.ecommerce.product.dto.request;

import java.math.BigDecimal;

import com.javadeeplab.ecommerce.product.enums.ProductStatus;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** PUT: full replacement of the mutable state. {@code version} is required for optimistic concurrency control. */
public record UpdateProductRequest(
        @NotBlank @Size(max = 200) String name,
        @Size(max = 2000) String description,

        @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal price,

        @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO-4217 code") String currency,

        @NotNull @PositiveOrZero Integer stockQuantity,
        @NotNull Long categoryId,
        @NotNull ProductStatus status,

        @Schema(description = "GET ile okunan version değeri", example = "0") @NotNull Long version) {}
