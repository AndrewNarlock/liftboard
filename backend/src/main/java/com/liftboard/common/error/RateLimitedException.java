package com.liftboard.common.error;

import java.time.Duration;
import java.util.Objects;

/**
 * Thrown when a caller has made too many requests. Answered with 429 and a {@code Retry-After}
 * header, so a well-behaved client knows when to try again.
 */
public class RateLimitedException extends ApiException {

    private static final long serialVersionUID = 1L;

    private final Duration retryAfter;

    /**
     * Creates the exception.
     *
     * @param retryAfter how long the caller should wait; rounded up to whole seconds in the header
     */
    public RateLimitedException(Duration retryAfter) {
        super(ErrorCode.RATE_LIMITED, "Too many attempts. Please wait a moment and try again.");
        this.retryAfter = Objects.requireNonNull(retryAfter, "retryAfter");
    }

    /**
     * Returns how long the caller should wait.
     *
     * @return a non-negative duration
     */
    public Duration retryAfter() {
        return retryAfter;
    }

    /**
     * Returns the wait in whole seconds, rounded up, as the {@code Retry-After} header needs.
     *
     * @return at least 1
     */
    public long retryAfterSeconds() {
        long seconds = retryAfter.toSeconds() + (retryAfter.toNanosPart() > 0 ? 1 : 0);
        return Math.max(1, seconds);
    }
}
