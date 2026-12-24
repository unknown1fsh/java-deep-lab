package com.javadeeplab.javacore.money.model;

import java.util.Arrays;

import com.javadeeplab.shared.exception.ResourceNotFoundException;

/** The experiments of the BigDecimal money lab, by URL slug. */
public enum MoneyExperiment {
    /** BREAK: {@code 0.1 + 0.2} in {@code double} is not 0.3. */
    DOUBLE_SUM("double-sum"),
    /** BREAK: adding 0.10 ten times in {@code double} does not give 1.0. */
    DOUBLE_LOOP("double-loop"),
    /** BREAK: {@code new BigDecimal(0.1)} keeps the binary error of the double. */
    BIGDECIMAL_FROM_DOUBLE("bigdecimal-from-double"),
    /** FIX: a BigDecimal built from a String or {@code valueOf} holds the decimal exactly. */
    BIGDECIMAL_FROM_STRING("bigdecimal-from-string"),
    /** COMPARE: {@code equals} also compares the scale, {@code compareTo} only the value. */
    EQUALS_VS_COMPARE_TO("equals-vs-compare-to"),
    /** BREAK: 10 / 3 has no exact decimal result, so {@code divide} without a rounding mode throws. */
    DIVIDE_NON_TERMINATING("divide-non-terminating"),
    /** FIX: a scale and a rounding mode make the division defined. */
    DIVIDE_WITH_SCALE("divide-with-scale"),
    /** COMPARE: rounding many halves with HALF_UP drifts upward, HALF_EVEN does not. */
    ROUNDING_BIAS("rounding-bias");

    private final String slug;

    MoneyExperiment(String slug) {
        this.slug = slug;
    }

    public String slug() {
        return slug;
    }

    public static MoneyExperiment fromSlug(String slug) {
        return Arrays.stream(values())
                .filter(experiment -> experiment.slug.equals(slug))
                .findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("Money experiment", slug));
    }
}
