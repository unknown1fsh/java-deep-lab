package com.javadeeplab.springcore.validation.constraint;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import java.time.LocalDate;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;

import com.javadeeplab.springcore.validation.dto.FieldOnlyBooking;
import com.javadeeplab.springcore.validation.dto.RangeCheckedBooking;

import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;

class CustomValidationConstraintsTest {

    private final Validator validator = plainValidator();

    @Test
    void skuRuleAcceptsOnlyThreeUppercaseLettersADashAndFourDigits() {
        SkuRule rule = new SkuRule();

        assertThat(rule.matches("ABC-1234")).isTrue();
        assertThat(rule.matches("abc-1234")).isFalse();
        assertThat(rule.matches("ABC-123")).isFalse();
        assertThat(rule.matches("AB-1234")).isFalse();
        assertThat(rule.matches("abc-1")).isFalse();
        assertThat(rule.matches(null)).isFalse();
    }

    @Test
    void skuValidatorUsesTheInjectedRuleAndLetsNotNullHandleNull() {
        SkuValidator validator = new SkuValidator(new SkuRule());
        ConstraintValidatorContext context = mock(ConstraintValidatorContext.class);

        assertThat(validator.isValid(null, context)).isTrue();
        assertThat(validator.isValid("ABC-1234", context)).isTrue();
        assertThat(validator.isValid("abc-1", context)).isFalse();
        assertThat(SkuValidator.class.getConstructors()).allMatch(c -> c.getParameterCount() == 1);
    }

    @Test
    void fieldOnlyBookingAcceptsAReversedRange() {
        Set<ConstraintViolation<FieldOnlyBooking>> violations =
                validator.validate(new FieldOnlyBooking(LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 5)));

        assertThat(violations).isEmpty();
    }

    @Test
    void dateRangeValidatorReportsTheReversedRangeOnCheckOut() {
        Set<ConstraintViolation<RangeCheckedBooking>> violations =
                validator.validate(new RangeCheckedBooking(LocalDate.of(2027, 1, 10), LocalDate.of(2027, 1, 5)));

        assertThat(violations).hasSize(1);
        ConstraintViolation<RangeCheckedBooking> violation =
                violations.iterator().next();
        assertThat(violation.getPropertyPath().toString()).isEqualTo("checkOut");
        assertThat(violation
                        .getConstraintDescriptor()
                        .getAnnotation()
                        .annotationType()
                        .getSimpleName())
                .isEqualTo("ValidDateRange");
        assertThat(violation.getMessage()).isEqualTo("check-out date must not be before check-in date");
    }

    @Test
    void dateRangeValidatorAcceptsAValidRange() {
        Set<ConstraintViolation<RangeCheckedBooking>> violations =
                validator.validate(new RangeCheckedBooking(LocalDate.of(2027, 1, 5), LocalDate.of(2027, 1, 10)));

        assertThat(violations).isEmpty();
    }

    @Test
    void dateRangeValidatorLetsNotNullReportMissingDates() {
        Set<ConstraintViolation<RangeCheckedBooking>> violations =
                validator.validate(new RangeCheckedBooking(LocalDate.of(2027, 1, 10), null));

        assertThat(violations).hasSize(1);
        assertThat(violations.iterator().next().getPropertyPath().toString()).isEqualTo("checkOut");
        assertThat(violations
                        .iterator()
                        .next()
                        .getConstraintDescriptor()
                        .getAnnotation()
                        .annotationType()
                        .getSimpleName())
                .isEqualTo("NotNull");
    }

    private static Validator plainValidator() {
        LocalValidatorFactoryBean validator = new LocalValidatorFactoryBean();
        validator.afterPropertiesSet();
        return validator;
    }
}
