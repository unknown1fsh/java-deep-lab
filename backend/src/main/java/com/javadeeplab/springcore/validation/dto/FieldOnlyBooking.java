package com.javadeeplab.springcore.validation.dto;

import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;

/**
 * Demo booking whose constraints are all field-level: {@code @NotNull} checks each date on its own. Both dates are
 * present, so validation passes even when {@code checkOut} is before {@code checkIn}.
 *
 * @param checkIn the check-in date
 * @param checkOut the check-out date
 */
public record FieldOnlyBooking(
        @NotNull LocalDate checkIn, @NotNull LocalDate checkOut) {}
