package com.javadeeplab.springcore.validation.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the custom validation lab, by URL slug. */
public enum CustomValidationLabExperiment {
    /** OBSERVED: a custom @ValidSku constraint rejects abc-1 and accepts ABC-1234 through a Spring-injected SkuRule. */
    CUSTOM_CONSTRAINT("custom-constraint"),
    /** BREAK: field-level @NotNull constraints accept a booking whose check-out is before its check-in. */
    FIELD_ONLY_DATES("field-only-dates"),
    /** FIX: a class-level @ValidDateRange constraint rejects the reversed range and reports it on checkOut. */
    CROSS_FIELD_DATES("cross-field-dates");

    private final String slug;

    CustomValidationLabExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static CustomValidationLabExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Custom validation experiment", slug));
    }
}
