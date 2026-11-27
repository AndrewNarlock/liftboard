package com.liftboard.common.outbox;

import java.time.Clock;
import java.time.Duration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The worker's side of the outbox: runs events the API did not finish right after commit (a crash,
 * a failed handler waiting for its retry), and deletes old processed events. Runs in the worker only.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class OutboxPollJob {

    private static final Logger log = LoggerFactory.getLogger(OutboxPollJob.class);

    /** How long processed events are kept for debugging. */
    public static final Duration RETENTION = Duration.ofDays(7);
    private static final int BATCH = 200;

    private final OutboxProcessor processor;
    private final Clock clock;

    /**
     * Creates the job.
     *
     * @param processor runs the events
     * @param clock the application clock
     */
    public OutboxPollJob(OutboxProcessor processor, Clock clock) {
        this.processor = processor;
        this.clock = clock;
    }

    /**
     * Runs up to one batch of due events. Every 5 seconds by default.
     *
     * @return how many ran successfully
     */
    @Scheduled(fixedDelayString = "${liftboard.outbox.poll-interval:PT5S}", initialDelayString = "PT10S")
    public int runDueEvents() {
        int processed = processor.processDue(BATCH);
        if (processed > 0) {
            log.info("Ran {} outbox events", processed);
        }
        return processed;
    }

    /**
     * Deletes processed events older than {@link #RETENTION}. Every hour.
     *
     * @return how many were deleted
     */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT5M")
    public int deleteOldEvents() {
        return processor.deleteProcessedBefore(clock.instant().minus(RETENTION));
    }
}
