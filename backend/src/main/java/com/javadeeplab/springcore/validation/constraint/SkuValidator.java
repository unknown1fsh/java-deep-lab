package com.javadeeplab.springcore.validation.constraint;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Checks a SKU against the {@link SkuRule} Spring bean. Hibernate Validator creates this validator through Spring's
 * {@code SpringConstraintValidatorFactory}, which asks the application's {@code AutowireCapableBeanFactory} for a bean
 * of this class, so the {@link SkuRule} dependency is injected through the constructor exactly like any other Spring
 * bean.
 */
public class SkuValidator implements ConstraintValidator<ValidSku, String> {

    private final SkuRule rule;

    /**
     * Creates the validator with the Spring-managed SKU rule. Hibernate Validator never calls this constructor
     * directly in the application; Spring's validator factory creates the instance and autowires the parameter.
     *
     * @param rule the Spring bean that holds the SKU pattern
     */
    public SkuValidator(SkuRule rule) {
        this.rule = rule;
    }

    @Override
    public boolean isValid(String value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        return rule.matches(value);
    }
}
