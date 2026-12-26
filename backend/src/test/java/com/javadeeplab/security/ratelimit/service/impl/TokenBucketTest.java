package com.javadeeplab.security.ratelimit.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class TokenBucketTest {
    private final LabTime time = new LabTime();
    private final TokenBucket bucket = new TokenBucket(5, time.withZone(ZoneOffset.UTC));

    @Test
    void consumesCapacityAndRefillsOneTokenPerSecond() {
        consumeCapacity();
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(false, 1));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(false, 1));

        time.advance(Duration.ofSeconds(2));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(true, 0));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(true, 0));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(false, 1));
    }

    @Test
    void preservesFractionalCreditAndRoundsRetryAfterUp() {
        consumeCapacity();
        time.advance(Duration.ofMillis(750));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(false, 1));
        time.advance(Duration.ofMillis(250));
        assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(true, 0));
    }

    @Test
    void capsRefillsAtCapacity() {
        consumeCapacity();
        time.advance(Duration.ofMinutes(1));
        consumeCapacity();
        assertThat(bucket.request().allowed()).isFalse();
    }

    private void consumeCapacity() {
        for (int token = 0; token < 5; token++) {
            assertThat(bucket.request()).isEqualTo(new TokenBucket.Decision(true, 0));
        }
    }
}
