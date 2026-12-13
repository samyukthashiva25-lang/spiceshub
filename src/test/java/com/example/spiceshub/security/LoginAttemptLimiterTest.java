package com.example.spiceshub.security;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.*;

class LoginAttemptLimiterTest {

    static class MutableClock extends Clock {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void blocksAfterMaxFailuresAndResetsAfterWindow() {
        MutableClock clock = new MutableClock();
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(clock);
        for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES; i++) {
            assertFalse(limiter.isBlocked("9999999999"));
            limiter.recordFailure("9999999999");
        }
        assertTrue(limiter.isBlocked("9999999999"));
        assertFalse(limiter.isBlocked("8888888888"));

        clock.now = clock.now.plus(LoginAttemptLimiter.WINDOW).plusSeconds(1);
        assertFalse(limiter.isBlocked("9999999999"));
    }

    @Test
    void successClearsFailures() {
        LoginAttemptLimiter limiter = new LoginAttemptLimiter(new MutableClock());
        for (int i = 0; i < LoginAttemptLimiter.MAX_FAILURES - 1; i++) limiter.recordFailure("k");
        limiter.recordSuccess("k");
        limiter.recordFailure("k");
        assertFalse(limiter.isBlocked("k"));
    }
}
