package com.javadeeplab.springcore.validation.constraint;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Class-level constraint for a booking whose check-out date must not be before its check-in date. It is placed on the
 * type, not on a field, because the rule needs both dates at once; {@link DateRangeValidator} reports a failure on the
 * {@code checkOut} property.
 */
@Target({ElementType.TYPE, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = DateRangeValidator.class)
@Documented
public @interface ValidDateRange {

    /**
     * The message reported when the check-out date is before the check-in date.
     *
     * @return the default violation message
     */
    String message() default "check-out date must not be before check-in date";

    /**
     * Validation groups this constraint belongs to.
     *
     * @return the validation groups
     */
    Class<?>[] groups() default {};

    /**
     * Payload carried with a violation of this constraint.
     *
     * @return the payload classes
     */
    Class<? extends Payload>[] payload() default {};
}
