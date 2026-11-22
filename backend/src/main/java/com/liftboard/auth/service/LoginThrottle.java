package com.liftboard.auth.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.liftboard.common.error.RateLimitedException;
import com.liftboard.common.text.Text;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/**
 * Exponential back-off per email address after failed logins (docs/PLAN.md section 7).
 *
 * <p>The first {@value #FREE_FAILURES} failures cost nothing. After that each failure locks the
 * address for 30 seconds, doubling every time, up to 15 minutes. A success clears the record.
 * Failures are tracked for every address, including ones with no account, so the lock itself
 * reveals nothing. State is in memory (see docs/security.md).
 */
@Component
public class LoginThrottle {

    /** Failures allowed before back-off starts. */
    static final int FREE_FAILURES = 5;
    /** First lock duration. */
    static final Duration BASE_LOCK = Duration.ofSeconds(30);
    /** Longest lock. */
    static final Duration MAX_LOCK = Duration.ofMinutes(15);

    private final Cache<String, State> failures = Caffeine.newBuilder()
            .maximumSize(100_000)
            .expireAfterAccess(Duration.ofHours(1))
            .build();
    private final Clock clock;

    /**
     * Creates the throttle.
     *
     * @param clock the application clock
     */
    public LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /**
     * Refuses a login attempt while the address is locked.
     *
     * @param email the address being signed in to
     * @throws RateLimitedException while locked, with the time left
     */
    public void checkAllowed(String email) {
        State state = failures.getIfPresent(key(email));
        Instant now = clock.instant();
        if (state != null && state.lockedUntil() != null && now.isBefore(state.lockedUntil())) {
            throw new RateLimitedException(Duration.between(now, state.lockedUntil()));
        }
    }

    /**
     * Records a failed attempt and, past the free failures, locks the address.
     *
     * @param email the address
     */
    public void recordFailure(String email) {
        Instant now = clock.instant();
        failures.asMap().compute(key(email), (k, old) -> {
            int count = (old == null ? 0 : old.count()) + 1;
            Instant lockedUntil = null;
            if (count > FREE_FAILURES) {
                lockedUntil = now.plus(lockFor(count));
            }
            return new State(count, lockedUntil);
        });
    }

    /**
     * Clears the record after a successful login.
     *
     * @param email the address
     */
    public void recordSuccess(String email) {
        failures.invalidate(key(email));
    }

    /**
     * Returns the lock that follows a given number of failures.
     *
     * @param failureCount failures so far, including the latest
     * @return zero up to {@link #FREE_FAILURES}, then 30 s, 60 s, 120 s, ... capped at 15 minutes
     */
    static Duration lockFor(int failureCount) {
        if (failureCount <= FREE_FAILURES) {
            return Duration.ZERO;
        }
        int doublings = Math.min(failureCount - FREE_FAILURES - 1, 20);
        Duration lock = BASE_LOCK.multipliedBy(1L << doublings);
        return lock.compareTo(MAX_LOCK) > 0 ? MAX_LOCK : lock;
    }

    private static String key(String email) {
        String normalized = Text.normalizeEmail(email);
        return normalized == null ? "" : normalized;
    }

    private record State(int count, Instant lockedUntil) {
    }
}
