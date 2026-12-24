package com.javadeeplab.springcore.validation.constraint;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

import jakarta.validation.Constraint;
import jakarta.validation.Payload;

/**
 * Custom field constraint for a SKU such as {@code ABC-1234}. The annotation only declares the rule; the logic lives
 * in {@link SkuValidator}, which checks the value against the {@link SkuRule} Spring bean.
 */
@Target({ElementType.FIELD, ElementType.PARAMETER, ElementType.ANNOTATION_TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Constraint(validatedBy = SkuValidator.class)
@Documented
public @interface ValidSku {

    /**
     * The message reported when the value does not match the SKU pattern.
     *
     * @return the default violation message
     */
    String message() default "must match the SKU pattern like ABC-1234";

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
