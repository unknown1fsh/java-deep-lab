package com.javadeeplab.springcore.validation.constraint;

import java.time.LocalDate;

import com.javadeeplab.springcore.validation.dto.RangeCheckedBooking;

import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

/**
 * Validates the whole {@link RangeCheckedBooking}: the check-out date must not be before the check-in date. Because a
 * class-level constraint sits on the object, this validator receives both dates. When the range is reversed it
 * disables the default violation (which would point at the class) and adds a violation on the {@code checkOut}
 * property so the error lands on the field the user has to fix.
 */
public class DateRangeValidator implements ConstraintValidator<ValidDateRange, RangeCheckedBooking> {

    @Override
    public boolean isValid(RangeCheckedBooking booking, ConstraintValidatorContext context) {
        if (booking == null || booking.checkIn() == null || booking.checkOut() == null) {
            return true;
        }
        LocalDate checkIn = booking.checkIn();
        LocalDate checkOut = booking.checkOut();
        if (checkOut.isBefore(checkIn)) {
            context.disableDefaultConstraintViolation();
            context.buildConstraintViolationWithTemplate(context.getDefaultConstraintMessageTemplate())
                    .addPropertyNode("checkOut")
                    .addConstraintViolation();
            return false;
        }
        return true;
    }
}
