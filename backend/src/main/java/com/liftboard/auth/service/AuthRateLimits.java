package com.liftboard.auth.service;

import com.liftboard.common.ratelimit.RateLimit;
import java.time.Duration;

/**
 * The rate limits on sign-in endpoints (docs/PLAN.md section 7). Per-email limits apply whether
 * or not the address has an account, so they reveal nothing.
 */
final class AuthRateLimits {

    static final RateLimit SIGNUP_PER_IP = new RateLimit("signup-ip", 10, Duration.ofHours(1));
    static final RateLimit SIGNUP_PER_EMAIL = new RateLimit("signup-email", 5, Duration.ofHours(1));
    static final RateLimit CODE_ENTRY_PER_IP = new RateLimit("code-ip", 30, Duration.ofMinutes(10));
    static final RateLimit LOGIN_PER_IP = new RateLimit("login-ip", 30, Duration.ofMinutes(5));
    static final RateLimit SOCIAL_PER_IP = new RateLimit("social-ip", 30, Duration.ofMinutes(5));
    static final RateLimit RESET_PER_IP = new RateLimit("reset-ip", 10, Duration.ofHours(1));
    static final RateLimit RESET_PER_EMAIL = new RateLimit("reset-email", 3, Duration.ofHours(1));
    static final RateLimit REFRESH_PER_IP = new RateLimit("refresh-ip", 60, Duration.ofMinutes(1));
    static final RateLimit USERNAME_CHECK_PER_IP = new RateLimit("username-ip", 60, Duration.ofMinutes(1));

    private AuthRateLimits() {
    }
}
