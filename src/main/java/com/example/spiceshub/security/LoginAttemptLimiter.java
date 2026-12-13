package com.example.spiceshub.security;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/** In-memory brute-force protection: too many failed logins for one phone number locks it briefly. */
@Component
public class LoginAttemptLimiter {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(15);

    private record Attempts(int failures, Instant windowStart) {
    }

    private final ConcurrentHashMap<String, Attempts> attempts = new ConcurrentHashMap<>();
    private final Clock clock;

    @Autowired
    public LoginAttemptLimiter() {
        this(Clock.systemUTC());
    }

    LoginAttemptLimiter(Clock clock) {
        this.clock = clock;
    }

    public boolean isBlocked(String key) {
        Attempts a = attempts.get(key);
        if (a == null) return false;
        if (a.windowStart().plus(WINDOW).isBefore(clock.instant())) {
            attempts.remove(key, a);
            return false;
        }
        return a.failures() >= MAX_FAILURES;
    }

    public void recordFailure(String key) {
        Instant now = clock.instant();
        attempts.compute(key, (k, a) -> (a == null || a.windowStart().plus(WINDOW).isBefore(now))
                ? new Attempts(1, now)
                : new Attempts(a.failures() + 1, a.windowStart()));
        if (attempts.size() > 50_000) {
            attempts.entrySet().removeIf(e -> e.getValue().windowStart().plus(WINDOW).isBefore(now));
        }
    }

    public void recordSuccess(String key) {
        attempts.remove(key);
    }
}
