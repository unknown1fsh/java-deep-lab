package com.javadeeplab.publicdemo.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.javadeeplab.publicdemo.config.PublicDemoProperties;

class AttackShieldTest {

    private static final PublicDemoProperties.Shield LIMITS =
            new PublicDemoProperties.Shield(true, Duration.ofMinutes(1), 100, 10, 3, 5, Duration.ofMinutes(10));

    private final MutableClock clock = new MutableClock();
    private final AttackShield shield = new AttackShield(LIMITS, clock);

    @Test
    void normalTrafficKeepsTheSiteOpen() {
        for (int i = 0; i < 98; i++) {
            shield.record("10.0.0.1", 200, false);
        }
        shield.record("10.0.0.2", 429, false);
        shield.record("10.0.0.3", 401, true);

        assertThat(shield.protectedFor()).isEmpty();
    }

    @Test
    void aFloodProtectsTheSiteForTheRestOfTheWindowPlusTheCooldown() {
        clock.advance(Duration.ofSeconds(20));
        for (int i = 0; i < 101; i++) {
            shield.record("10.0.0." + (i % 50), 200, false);
        }

        assertThat(shield.protectedFor()).contains(Duration.ofSeconds(40).plus(Duration.ofMinutes(10)));
    }

    @Test
    void manyRateLimitedClientsTripItEvenWhenEachStaysSmall() {
        for (int i = 1; i <= 4; i++) {
            shield.record("203.0.113." + i, 429, false);
        }

        assertThat(shield.protectedFor()).isPresent();
    }

    @Test
    void manyRateLimitedAnswersTripIt() {
        for (int i = 0; i < 11; i++) {
            shield.record("203.0.113.1", 429, false);
        }

        assertThat(shield.protectedFor()).isPresent();
    }

    @Test
    void failedLoginsFromAllClientsTripIt() {
        for (int i = 0; i < 6; i++) {
            shield.record("198.51.100." + i, 401, true);
        }

        assertThat(shield.protectedFor()).isPresent();
    }

    @Test
    void aQuietSiteReopensAfterTheCooldown() {
        for (int i = 0; i < 6; i++) {
            shield.record("198.51.100.1", 401, true);
        }
        clock.advance(Duration.ofMinutes(11).minusSeconds(1));
        assertThat(shield.protectedFor()).isPresent();

        clock.advance(Duration.ofSeconds(1));
        assertThat(shield.protectedFor()).isEmpty();
    }

    @Test
    void anAttackThatGoesOnKeepsTheSiteProtected() {
        for (int i = 0; i < 101; i++) {
            shield.record("10.0.0.1", 200, false);
        }
        clock.advance(Duration.ofMinutes(5));
        for (int i = 0; i < 101; i++) {
            shield.record("10.0.0.1", 503, false);
        }

        clock.advance(Duration.ofMinutes(8));
        assertThat(shield.protectedFor()).isPresent();
    }

    private static final class MutableClock extends Clock {
        private Instant now = Instant.parse("2026-12-23T10:00:00Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
