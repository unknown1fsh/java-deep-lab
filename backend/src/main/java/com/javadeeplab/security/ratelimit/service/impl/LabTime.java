package com.javadeeplab.security.ratelimit.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.time.InstantSource;

final class LabTime implements InstantSource {
    private Instant now = Instant.EPOCH;

    @Override
    public Instant instant() {
        return now;
    }

    void advance(Duration duration) {
        now = now.plus(duration);
    }
}
