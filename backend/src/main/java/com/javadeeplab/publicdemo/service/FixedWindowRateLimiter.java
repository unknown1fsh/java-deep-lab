package com.javadeeplab.publicdemo.service;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * In-memory fixed-window counter. Each key gets {@code limit} hits per window; the window starts with the key's first
 * hit. Enough for a single-instance demo; several instances would each count on their own.
 *
 * <p>The number of tracked keys is capped: when the cap is reached, expired windows are dropped first and, if that is
 * not enough, every counter is reset. Resetting lets a flood of fresh keys through for one window rather than letting
 * it exhaust memory.
 */
public final class FixedWindowRateLimiter {

    /** Outcome of one hit; {@code retryAfter} is how long until the key's window resets. */
    public record Decision(boolean allowed, Duration retryAfter) {}

    private final Duration window;
    private final int maxKeys;
    private final Clock clock;
    private final Map<String, Window> windows = new ConcurrentHashMap<>();

    public FixedWindowRateLimiter(Duration window, int maxKeys, Clock clock) {
        if (window.isZero() || window.isNegative() || maxKeys < 1) {
            throw new IllegalArgumentException("window must be positive and maxKeys at least 1");
        }
        this.window = window;
        this.maxKeys = maxKeys;
        this.clock = clock;
    }

    public Decision hit(String key, int limit) {
        long now = clock.millis();
        if (!windows.containsKey(key) && windows.size() >= maxKeys) {
            evict(now);
        }
        Window current = windows.compute(key, (k, existing) -> {
            if (existing == null || now - existing.start >= window.toMillis()) {
                return new Window(now, 1);
            }
            return new Window(existing.start, existing.count + 1);
        });
        if (current.count <= limit) {
            return new Decision(true, Duration.ZERO);
        }
        long remaining = Math.max(1, current.start + window.toMillis() - now);
        return new Decision(false, Duration.ofMillis(remaining));
    }

    int trackedKeys() {
        return windows.size();
    }

    private synchronized void evict(long now) {
        windows.entrySet().removeIf(entry -> now - entry.getValue().start >= window.toMillis());
        if (windows.size() >= maxKeys) {
            windows.clear();
        }
    }

    private record Window(long start, int count) {}
}
