package com.liftboard.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.common.error.RateLimitedException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Exponential back-off after failed logins. */
class LoginThrottleTest {

    @Test
    void theFirstFiveFailuresAreFreeThenTheLockDoublesUpToFifteenMinutes() {
        assertThat(LoginThrottle.lockFor(5)).isZero();
        assertThat(LoginThrottle.lockFor(6)).isEqualTo(Duration.ofSeconds(30));
        assertThat(LoginThrottle.lockFor(7)).isEqualTo(Duration.ofSeconds(60));
        assertThat(LoginThrottle.lockFor(8)).isEqualTo(Duration.ofSeconds(120));
        assertThat(LoginThrottle.lockFor(11)).isEqualTo(Duration.ofMinutes(15));
        assertThat(LoginThrottle.lockFor(1000)).isEqualTo(Duration.ofMinutes(15));
    }

    @Test
    void locksAfterTheFreeFailuresUnlocksLaterAndResetsOnSuccess() {
        MutableClock clock = new MutableClock(Instant.parse("2026-11-22T12:00:00Z"));
        LoginThrottle throttle = new LoginThrottle(clock);
        for (int i = 0; i < 6; i++) {
            throttle.checkAllowed("Sam@Example.com");
            throttle.recordFailure("sam@example.com");
        }

        assertThatThrownBy(() -> throttle.checkAllowed("SAM@example.com")).isInstanceOf(RateLimitedException.class);
        clock.advance(Duration.ofSeconds(31));
        throttle.checkAllowed("sam@example.com");
        throttle.recordSuccess("sam@example.com");
        throttle.recordFailure("sam@example.com");
        throttle.checkAllowed("sam@example.com");
        throttle.checkAllowed("other@example.com");
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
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
