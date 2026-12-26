package com.javadeeplab.security.ratelimit.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class LoginAttemptGuardTest {
    private static final String ALICE = "alice";
    private final LabTime time = new LabTime();
    private final LoginAttemptGuard guard =
            new LoginAttemptGuard(5, Duration.ofMinutes(15), time.withZone(ZoneOffset.UTC));

    @Test
    void locksAtThresholdAndKeepsSeparateUserCounters() {
        for (int failure = 0; failure < 4; failure++) {
            guard.recordFailure(ALICE);
            assertThat(guard.isLocked(ALICE)).isFalse();
        }
        guard.recordFailure(ALICE);
        assertThat(guard.isLocked(ALICE)).isTrue();
        assertThat(guard.failureCount(ALICE)).isEqualTo(5);
        assertThat(guard.isLocked("other")).isFalse();
        assertThat(guard.failureCount("other")).isZero();
    }

    @Test
    void expiresAtDeadlineAndStartsAFreshStreakOnFailure() {
        for (int failure = 0; failure < 5; failure++) {
            guard.recordFailure(ALICE);
        }
        time.advance(Duration.ofMinutes(15).minusSeconds(1));
        guard.recordFailure(ALICE);
        assertThat(guard.isLocked(ALICE)).isTrue();
        assertThat(guard.failureCount(ALICE)).isEqualTo(5);

        time.advance(Duration.ofSeconds(1));
        assertThat(guard.isLocked(ALICE)).isFalse();
        guard.recordFailure(ALICE);
        assertThat(guard.isLocked(ALICE)).isFalse();
        assertThat(guard.failureCount(ALICE)).isEqualTo(1);
    }

    @Test
    void successfulAuthenticationClearsOnlyThatUsersFailures() {
        guard.recordFailure(ALICE);
        guard.recordFailure("other");
        guard.recordSuccess(ALICE);
        assertThat(guard.failureCount(ALICE)).isZero();
        assertThat(guard.failureCount("other")).isEqualTo(1);
    }
}
