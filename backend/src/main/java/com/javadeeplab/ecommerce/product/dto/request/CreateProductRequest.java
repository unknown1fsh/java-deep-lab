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

public record CreateProductRequest(
        @Schema(example = "JDL-BOOK-100")
        @NotBlank @Size(max = 64) @Pattern(regexp = "[A-Z0-9-]+", message = "must contain only upper-case letters, digits and '-'") String sku,

        @Schema(example = "Effective Transactions") @NotBlank @Size(max = 200) String name,

        @Size(max = 2000) String description,

        @Schema(example = "349.90") @NotNull @DecimalMin("0.00") @Digits(integer = 17, fraction = 2) BigDecimal price,

        @Schema(example = "TRY") @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "must be an ISO-4217 code") String currency,

        @Schema(example = "25") @NotNull @PositiveOrZero Integer stockQuantity,
        @Schema(example = "1") @NotNull Long categoryId,
        ProductStatus status) {}
