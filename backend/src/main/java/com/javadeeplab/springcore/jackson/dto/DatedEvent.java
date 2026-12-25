package com.javadeeplab.springcore.jackson.dto;

import java.time.Instant;
import java.time.LocalDate;

/** Fixed java.time values serialized by the dates experiment; no clock is read. */
public record DatedEvent(LocalDate date, Instant instant) {}
