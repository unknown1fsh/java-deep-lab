package com.javadeeplab.springcore.validation.dto;

import com.javadeeplab.springcore.validation.constraint.ValidSku;

/**
 * Demo request for the custom {@link ValidSku} constraint. The constraint sits on the {@code sku} field, so the
 * property path of its violation is {@code sku}.
 *
 * @param sku the SKU to check against the SkuRule pattern
 */
public record SkuRequest(@ValidSku String sku) {}
