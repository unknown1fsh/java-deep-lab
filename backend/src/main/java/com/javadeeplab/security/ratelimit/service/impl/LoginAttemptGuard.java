package com.javadeeplab.security.ratelimit.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

final class LoginAttemptGuard {
    private final int threshold;
    private final Duration lockDuration;
    private final Clock clock;
    private final Map<String, Failures> attempts = new HashMap<>();

    LoginAttemptGuard(int threshold, Duration lockDuration, Clock clock) {
        this.threshold = threshold;
        this.lockDuration = lockDuration;
        this.clock = clock;
    }

    boolean isLocked(String username) {
        return isLocked(attempts.get(username), clock.instant());
    }

    void recordFailure(String username) {
        Instant now = clock.instant();
        Failures previous = attempts.get(username);
        if (isLocked(previous, now)) {
            return;
        }
        int count = previous == null || previous.lockedUntil() != null ? 1 : previous.count() + 1;
        attempts.put(username, new Failures(count, count == threshold ? now.plus(lockDuration) : null));
    }

    void recordSuccess(String username) {
        attempts.remove(username);
    }

    int failureCount(String username) {
        Failures failures = attempts.get(username);
        return failures == null ? 0 : failures.count();
    }

    private static boolean isLocked(Failures failures, Instant now) {
        return failures != null && failures.lockedUntil() != null && now.isBefore(failures.lockedUntil());
    }

    private record Failures(int count, Instant lockedUntil) {}
}
