package com.javadeeplab.stepper.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code lab.stepper.*}: limits of the step-by-step lab control channel (TE-05).
 *
 * @param idleTimeout a run with no command for this long is abandoned: its threads are stopped and it is removed
 * @param cleanupInterval how often abandoned runs are looked for
 * @param stepTimeout how long one step may take before the run is reported as stuck
 * @param maxRunsPerConnection runs one WebSocket connection may hold at the same time
 * @param maxRuns runs the whole server may hold at the same time (each run owns real threads)
 * @param maxStartsPerMinute runs one connection may start per minute, so start/cancel loops cannot churn threads
 * @param maxMessageBytes largest command a client may send
 */
@ConfigurationProperties(prefix = "lab.stepper")
public record StepperProperties(
        @DefaultValue("2m") Duration idleTimeout,
        @DefaultValue("15s") Duration cleanupInterval,
        @DefaultValue("2s") Duration stepTimeout,
        @DefaultValue("3") int maxRunsPerConnection,
        @DefaultValue("40") int maxRuns,
        @DefaultValue("20") int maxStartsPerMinute,
        @DefaultValue("4096") int maxMessageBytes) {}
