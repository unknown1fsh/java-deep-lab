package com.javadeeplab.springcore.validation.dto;

import java.time.LocalDate;

import com.javadeeplab.springcore.validation.constraint.ValidDateRange;

import jakarta.validation.constraints.NotNull;

/**
 * Demo booking protected by a class-level constraint: {@link ValidDateRange} sits on the type and hands the whole
 * record to DateRangeValidator, which can compare {@code checkOut} with {@code checkIn} and report the violation on
 * the {@code checkOut} property. {@code @NotNull} still covers each date on its own.
 *
 * @param checkIn the check-in date
 * @param checkOut the check-out date, which must not be before {@code checkIn}
 */
@ValidDateRange
public record RangeCheckedBooking(
        @NotNull LocalDate checkIn, @NotNull LocalDate checkOut) {}
