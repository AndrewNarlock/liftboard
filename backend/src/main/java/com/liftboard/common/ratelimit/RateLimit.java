package com.liftboard.common.ratelimit;

import java.time.Duration;
import java.util.Objects;

/**
 * One rate-limit rule: at most {@code capacity} requests per {@code period} for each key.
 *
 * <p>Tokens refill smoothly over the period, so a caller who waits gets requests back gradually
 * instead of all at once at the end of a window.
 *
 * @param name a short, stable name used in bucket keys and logs, for example {@code login-ip}
 * @param capacity how many requests are allowed per period; also the largest burst
 * @param period how long it takes to refill the full capacity
 */
public record RateLimit(String name, long capacity, Duration period) {

    /** Checks the values. */
    public RateLimit {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(period, "period");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (capacity < 1) {
            throw new IllegalArgumentException("capacity must be at least 1");
        }
        if (period.isNegative() || period.isZero()) {
            throw new IllegalArgumentException("period must be positive");
        }
    }
}
