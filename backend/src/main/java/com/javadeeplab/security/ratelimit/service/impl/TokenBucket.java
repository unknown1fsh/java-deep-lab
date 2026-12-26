package com.javadeeplab.security.ratelimit.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/** Refills continuously at one token per second, using nanoseconds of credit. */
final class TokenBucket {
    private static final long TOKEN = Duration.ofSeconds(1).toNanos();

    private final long capacity;
    private final Clock clock;
    private Instant lastRefill;
    private long credit;

    TokenBucket(int capacity, Clock clock) {
        this.capacity = capacity * TOKEN;
        this.clock = clock;
        this.credit = this.capacity;
        this.lastRefill = clock.instant();
    }

    Decision request() {
        Instant now = clock.instant();
        Duration elapsed = Duration.between(lastRefill, now);
        long missing = capacity - credit;
        if (elapsed.compareTo(Duration.ofNanos(missing)) >= 0) {
            credit = capacity;
        } else {
            credit += elapsed.toNanos();
        }
        lastRefill = now;
        if (credit < TOKEN) {
            return new Decision(false, Math.ceilDiv(TOKEN - credit, TOKEN));
        }
        credit -= TOKEN;
        return new Decision(true, 0);
    }

    record Decision(boolean allowed, long retryAfterSeconds) {}
}
