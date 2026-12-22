package com.javadeeplab.trace.config;

import java.time.Duration;
import java.util.List;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code lab.trace.*} — limits and retention of the Learning Trace Engine.
 */
@ConfigurationProperties(prefix = "lab.trace")
public record TraceProperties(
        @DefaultValue("true") boolean enabled,
        @DefaultValue("300") int maxTraces,
        @DefaultValue("1000") int maxEventsPerTrace,
        @DefaultValue("30m") Duration retention,
        @DefaultValue("2000") int replayBufferSize,
        @DefaultValue("10000") int streamQueueCapacity,
        @DefaultValue("30m") Duration emitterTimeout,
        @DefaultValue("2000") int maxSummaryLength,
        @DefaultValue({"/api/"}) List<String> includedPathPrefixes,

        @DefaultValue({
            "/api/v1/traces",
            "/api/v1/sources",
            "/api/v1/laboratories",
            "/api/v1/security/filter-chain",
            "/api/v1/lab-control",
            "/api/v1/runtime"
        })
        List<String> excludedPathPrefixes) {}
