package com.javadeeplab.publicdemo.service;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;

/**
 * Site-wide protection mode for the public demo. It counts every request in fixed windows, together with the
 * {@code 429} answers, the distinct IPs that got them, and failed password logins. When a window crosses any limit,
 * the site is protected until {@code cooldown} after that window: requests keep being counted meanwhile, so an attack
 * that goes on keeps the site protected, and a quiet site reopens on its own.
 *
 * <p>Per-IP budgets ({@link FixedWindowRateLimiter}) stop one noisy client; this stops many clients at once, which
 * per-IP budgets cannot see. Memory is bounded: the set of limited IPs holds at most {@code maxRateLimitedClients + 1}
 * entries per window.
 */
public final class AttackShield {

    private static final Logger log = LoggerFactory.getLogger(AttackShield.class);

    private final PublicDemoProperties.Shield limits;
    private final Clock clock;

    private long windowStart;
    private int requests;
    private int rateLimited;
    private int failedLogins;
    private final Set<String> rateLimitedClients = new HashSet<>();
    private volatile long protectedUntil;

    public AttackShield(PublicDemoProperties.Shield limits, Clock clock) {
        if (limits.window().isZero()
                || limits.window().isNegative()
                || limits.cooldown().isNegative()) {
            throw new IllegalArgumentException("shield window must be positive and cooldown not negative");
        }
        this.limits = limits;
        this.clock = clock;
        this.windowStart = clock.millis();
    }

    /** How long the site stays protected, or empty when it is open. */
    public Optional<Duration> protectedFor() {
        long remaining = protectedUntil - clock.millis();
        return remaining > 0 ? Optional.of(Duration.ofMillis(remaining)) : Optional.empty();
    }

    /**
     * Counts one finished request.
     *
     * @param ip the client address
     * @param status the response status
     * @param failedLogin whether it was a password login that failed
     */
    public synchronized void record(String ip, int status, boolean failedLogin) {
        long now = clock.millis();
        if (now - windowStart >= limits.window().toMillis()) {
            windowStart = now;
            requests = 0;
            rateLimited = 0;
            failedLogins = 0;
            rateLimitedClients.clear();
        }
        requests++;
        if (status == 429) {
            rateLimited++;
            if (rateLimitedClients.size() <= limits.maxRateLimitedClients()) {
                rateLimitedClients.add(ip);
            }
        }
        if (failedLogin) {
            failedLogins++;
        }
        String reason = crossedLimit();
        if (reason != null) {
            long until =
                    windowStart + limits.window().toMillis() + limits.cooldown().toMillis();
            if (protectedUntil <= now) {
                log.warn("Protection mode on for {}: {}", Duration.ofMillis(until - now), reason);
            }
            protectedUntil = Math.max(protectedUntil, until);
        }
    }

    private String crossedLimit() {
        if (requests > limits.maxRequests()) {
            return requests + " requests in one window (limit " + limits.maxRequests() + ")";
        }
        if (rateLimited > limits.maxRateLimited()) {
            return rateLimited + " rate-limited answers in one window (limit " + limits.maxRateLimited() + ")";
        }
        if (rateLimitedClients.size() > limits.maxRateLimitedClients()) {
            return "more than " + limits.maxRateLimitedClients() + " rate-limited IPs in one window";
        }
        if (failedLogins > limits.maxFailedLogins()) {
            return failedLogins + " failed logins in one window (limit " + limits.maxFailedLogins() + ")";
        }
        return null;
    }
}
