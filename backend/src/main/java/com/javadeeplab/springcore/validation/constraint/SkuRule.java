package com.javadeeplab.springcore.validation.constraint;

import java.util.regex.Pattern;

import org.springframework.stereotype.Component;

/**
 * The SKU rule used by {@link SkuValidator}. It is an ordinary Spring bean so the lab can show that a constraint
 * validator created by Spring's {@code SpringConstraintValidatorFactory} receives dependencies by constructor
 * injection. One SKU is three uppercase letters, a dash and four digits, for example {@code ABC-1234}.
 */
@Component
public class SkuRule {

    /** The accepted SKU pattern. */
    public static final String PATTERN = "^[A-Z]{3}-\\d{4}$";

    private final Pattern pattern = Pattern.compile(PATTERN);

    /**
     * Checks whether a value follows the SKU pattern.
     *
     * @param value the candidate SKU; {@code null} is rejected
     * @return {@code true} when the whole value matches {@link #PATTERN}
     */
    public boolean matches(String value) {
        return value != null && pattern.matcher(value).matches();
    }
}
