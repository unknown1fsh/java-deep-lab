package com.javadeeplab.publicdemo.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code lab.public-demo.*}: hardening for an internet-facing demo (issue #38). Everything here is inert unless
 * {@code enabled} is true, which only the {@code public-demo} profile sets.
 *
 * @param enabled turns on rate limiting, the request size limit and the scheduled data reset
 * @param dataResetInterval how often every resettable lab returns to its seed data
 * @param maxRequestBytes largest request body accepted; larger ones are rejected with 413
 * @param rateLimit request budgets per client
 * @param shield site-wide protection mode against floods and attacks
 */
@ConfigurationProperties(prefix = "lab.public-demo")
public record PublicDemoProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("15m") Duration dataResetInterval,
        @DefaultValue("16384") long maxRequestBytes,
        @DefaultValue RateLimit rateLimit,
        @DefaultValue Shield shield) {

    /**
     * Fixed-window budgets for {@code /api/**} requests. A client is limited by every budget that applies to it.
     *
     * @param window length of one counting window
     * @param perIp requests one client IP may send per window
     * @param perSession requests one lab session ({@code X-Lab-Session}) may send per window, whatever its IP
     * @param loginPerIp password logins ({@code POST /api/v1/auth/login}) one IP may attempt per window
     * @param maxTrackedClients counters kept in memory; past this the oldest windows are dropped (memory safety)
     */
    public record RateLimit(
            @DefaultValue("1m") Duration window,
            @DefaultValue("120") int perIp,
            @DefaultValue("120") int perSession,
            @DefaultValue("5") int loginPerIp,
            @DefaultValue("10000") int maxTrackedClients) {}

    /**
     * Protection mode: when the whole site sees traffic no visitor produces, every request except the health check
     * gets a maintenance page (503) until the attack has been quiet for {@code cooldown}. Counts are site-wide, so a
     * distributed attack trips it even when each IP stays under its own budget.
     *
     * @param enabled turns protection mode on
     * @param window length of one counting window
     * @param maxRequests requests per window, over all clients, static files included
     * @param maxRateLimited {@code 429} answers per window
     * @param maxRateLimitedClients distinct IPs answered {@code 429} per window
     * @param maxFailedLogins failed password logins per window, over all clients
     * @param cooldown how long protection lasts after the last window that crossed a limit
     */
    public record Shield(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("1m") Duration window,
            @DefaultValue("3000") int maxRequests,
            @DefaultValue("300") int maxRateLimited,
            @DefaultValue("25") int maxRateLimitedClients,
            @DefaultValue("60") int maxFailedLogins,
            @DefaultValue("10m") Duration cooldown) {}
}
