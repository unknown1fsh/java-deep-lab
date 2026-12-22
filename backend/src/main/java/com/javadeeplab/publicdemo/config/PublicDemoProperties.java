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
 */
@ConfigurationProperties(prefix = "lab.public-demo")
public record PublicDemoProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("15m") Duration dataResetInterval,
        @DefaultValue("16384") long maxRequestBytes,
        @DefaultValue RateLimit rateLimit) {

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
}
