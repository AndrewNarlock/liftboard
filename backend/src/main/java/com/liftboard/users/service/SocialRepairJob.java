package com.liftboard.users.service;

import com.liftboard.users.repository.SocialQueries;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nightly upkeep of the follow graph (docs/PLAN.md section 14.3): recounts anyone whose stored
 * counts drifted from {@code follows}, and forgets declined requests older than the cooldown so they
 * can be sent again. Runs in the worker only.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class SocialRepairJob {

    private static final Logger log = LoggerFactory.getLogger(SocialRepairJob.class);

    private final SocialQueries social;
    private final SocialProperties properties;
    private final Clock clock;

    /**
     * Creates the job.
     *
     * @param social recounts and clean-up
     * @param properties the decline cooldown
     * @param clock the application clock
     */
    public SocialRepairJob(SocialQueries social, SocialProperties properties, Clock clock) {
        this.social = social;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Repairs counts and removes old declines. Every 24 hours.
     *
     * @return how many people's counts were corrected
     */
    @Scheduled(fixedDelayString = "PT24H", initialDelayString = "PT15M")
    @Transactional
    public int repair() {
        int corrected = social.recountAll();
        int forgotten = social.deleteDeclinesBefore(clock.instant().minus(properties.declineCooldown()));
        if (corrected > 0) {
            log.warn("Corrected follow counts for {} people", corrected);
        }
        if (forgotten > 0) {
            log.info("Forgot {} declined follow requests", forgotten);
        }
        return corrected;
    }
}
