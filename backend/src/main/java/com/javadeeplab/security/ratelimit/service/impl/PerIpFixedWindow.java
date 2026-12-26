package com.javadeeplab.security.ratelimit.service.impl;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

final class PerIpFixedWindow {
    private final int limit;
    private final Duration duration;
    private final Clock clock;
    private final Map<String, Window> windows = new HashMap<>();

    PerIpFixedWindow(int limit, Duration duration, Clock clock) {
        this.limit = limit;
        this.duration = duration;
        this.clock = clock;
    }

    boolean allow(String ip) {
        Instant now = clock.instant();
        Window window = windows.get(ip);
        if (window == null || !now.isBefore(window.endsAt())) {
            window = new Window(now.plus(duration), 0);
        }
        if (window.accepted() == limit) {
            return false;
        }
        windows.put(ip, new Window(window.endsAt(), window.accepted() + 1));
        return true;
    }

    private record Window(Instant endsAt, int accepted) {}
}
