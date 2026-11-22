package com.liftboard.auth.service;

import com.liftboard.auth.repository.OneTimeCodeRepository;
import com.liftboard.auth.repository.PendingSignupRepository;
import com.liftboard.auth.repository.RefreshTokenRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes expired refresh tokens, pending signups and codes, so these tables stay small. Runs in
 * the worker only. Rows are kept for a day after expiry, which is harmless and helps when looking
 * into an incident.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class AuthCleanupJob {

    private static final Logger log = LoggerFactory.getLogger(AuthCleanupJob.class);
    static final Duration KEEP_AFTER_EXPIRY = Duration.ofDays(1);

    private final RefreshTokenRepository tokens;
    private final PendingSignupRepository pending;
    private final OneTimeCodeRepository codes;
    private final Clock clock;

    /**
     * Creates the job.
     *
     * @param tokens refresh tokens
     * @param pending pending signups
     * @param codes one-time codes
     * @param clock the application clock
     */
    public AuthCleanupJob(RefreshTokenRepository tokens, PendingSignupRepository pending, OneTimeCodeRepository codes,
            Clock clock) {
        this.tokens = tokens;
        this.pending = pending;
        this.codes = codes;
        this.clock = clock;
    }

    /**
     * Deletes expired rows. Runs every hour.
     *
     * @return how many rows were deleted in total
     */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT3M")
    @Transactional
    public int deleteExpired() {
        Instant cutoff = clock.instant().minus(KEEP_AFTER_EXPIRY);
        int deleted = tokens.deleteExpiredBefore(cutoff) + pending.deleteExpiredBefore(cutoff)
                + codes.deleteExpiredBefore(cutoff);
        if (deleted > 0) {
            log.info("Deleted {} expired sign-in rows", deleted);
        }
        return deleted;
    }
}
