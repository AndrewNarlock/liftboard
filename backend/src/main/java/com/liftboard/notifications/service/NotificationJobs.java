package com.liftboard.notifications.service;

import com.liftboard.notifications.repository.NotificationQueries;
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
 * The notification jobs, run by the worker only: the push batch every minute, and a daily clean-up
 * of old notifications and push records (docs/adr/0017).
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class NotificationJobs {

    private static final Logger log = LoggerFactory.getLogger(NotificationJobs.class);
    /** Push records are only needed for the 24-hour cap. */
    static final Duration PUSH_LOG_RETENTION = Duration.ofDays(2);

    private final PushDispatcher dispatcher;
    private final NotificationQueries queries;
    private final NotificationProperties properties;
    private final Clock clock;

    /**
     * Creates the jobs.
     *
     * @param dispatcher sends due pushes
     * @param queries deletes old rows
     * @param properties how long notifications are kept
     * @param clock the application clock
     */
    public NotificationJobs(PushDispatcher dispatcher, NotificationQueries queries, NotificationProperties properties,
            Clock clock) {
        this.dispatcher = dispatcher;
        this.queries = queries;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Sends due pushes. Every minute.
     *
     * @return how many pushes were sent
     */
    @Scheduled(fixedDelayString = "PT1M", initialDelayString = "PT30S")
    public int pushDue() {
        return dispatcher.runOnce();
    }

    /**
     * Deletes old notifications and push records. Every 24 hours.
     *
     * @return how many rows were deleted
     */
    @Scheduled(fixedDelayString = "PT24H", initialDelayString = "PT25M")
    @Transactional
    public int cleanUp() {
        Instant now = clock.instant();
        int deleted = queries.deleteOld(now.minus(properties.retention()), now.minus(PUSH_LOG_RETENTION));
        if (deleted > 0) {
            log.info("Deleted {} old notifications and push records", deleted);
        }
        return deleted;
    }
}
