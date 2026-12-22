package com.javadeeplab.publicdemo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class FixedWindowRateLimiterTest {

    private final MutableClock clock = new MutableClock();

    @Test
    void allowsTheLimitThenRejectsUntilTheWindowEnds() {
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(Duration.ofMinutes(1), 100, clock);

        for (int i = 0; i < 3; i++) {
            assertThat(limiter.hit("ip:a", 3).allowed()).isTrue();
        }
        clock.advance(Duration.ofSeconds(20));
        FixedWindowRateLimiter.Decision rejected = limiter.hit("ip:a", 3);
        assertThat(rejected.allowed()).isFalse();
        assertThat(rejected.retryAfter()).isEqualTo(Duration.ofSeconds(40));
        assertThat(limiter.hit("ip:b", 3).allowed())
                .as("other keys keep their own budget")
                .isTrue();

        clock.advance(Duration.ofSeconds(40));
        assertThat(limiter.hit("ip:a", 3).allowed()).as("a new window starts").isTrue();
    }

    @Test
    void memoryStaysBoundedByDroppingExpiredWindowsFirst() {
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(Duration.ofMinutes(1), 3, clock);
        limiter.hit("old-1", 1);
        limiter.hit("old-2", 1);
        clock.advance(Duration.ofMinutes(2));
        limiter.hit("live", 1);
        limiter.hit("live", 1);

        limiter.hit("new", 1);

        assertThat(limiter.trackedKeys()).isEqualTo(2);
        assertThat(limiter.hit("live", 1).allowed())
                .as("the live window survived eviction")
                .isFalse();
    }

    @Test
    void aFloodOfFreshKeysNeitherGrowsTheMapNorResetsLiveBudgets() {
        FixedWindowRateLimiter limiter = new FixedWindowRateLimiter(Duration.ofMinutes(1), 50, clock);
        limiter.hit("login:victim", 1);
        assertThat(limiter.hit("login:victim", 1).allowed()).isFalse();

        for (int i = 0; i < 1_000; i++) {
            limiter.hit("session:" + i, 1);
        }

        assertThat(limiter.trackedKeys()).isLessThanOrEqualTo(50);
        assertThat(limiter.hit("login:victim", 1).allowed())
                .as("the flood did not wipe an exhausted budget")
                .isFalse();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-22T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
