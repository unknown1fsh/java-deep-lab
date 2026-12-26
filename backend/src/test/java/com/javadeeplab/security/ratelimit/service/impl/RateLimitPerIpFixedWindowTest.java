package com.javadeeplab.security.ratelimit.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class RateLimitPerIpFixedWindowTest {
    private static final String FIRST_IP = "192.0.2.1";
    private static final String SECOND_IP = "192.0.2.2";
    private final LabTime time = new LabTime();
    private final PerIpFixedWindow window =
            new PerIpFixedWindow(5, Duration.ofMinutes(1), time.withZone(ZoneOffset.UTC));

    @Test
    void blocksTheSixthAttemptAndTracksIpsIndependently() {
        consumeLimit();
        assertThat(window.allow(FIRST_IP)).isFalse();
        assertThat(window.allow(SECOND_IP)).isTrue();
    }

    @Test
    void opensANewWindowAtTheDeadlineEvenAfterRepeatedRejections() {
        consumeLimit();
        time.advance(Duration.ofSeconds(59));
        assertThat(window.allow(FIRST_IP)).isFalse();
        assertThat(window.allow(FIRST_IP)).isFalse();
        time.advance(Duration.ofSeconds(1));
        consumeLimit();
        assertThat(window.allow(FIRST_IP)).isFalse();
    }

    private void consumeLimit() {
        for (int attempt = 0; attempt < 5; attempt++) {
            assertThat(window.allow(FIRST_IP)).isTrue();
        }
    }
}
