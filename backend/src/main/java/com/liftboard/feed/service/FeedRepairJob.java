package com.liftboard.feed.service;

import com.liftboard.feed.repository.FeedQueries;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Nightly repair of like and comment counts: recounts any post whose stored counts drifted from its
 * likes and comments. Runs in the worker only.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class FeedRepairJob {

    private static final Logger log = LoggerFactory.getLogger(FeedRepairJob.class);

    private final FeedQueries queries;

    /**
     * Creates the job.
     *
     * @param queries recounts
     */
    public FeedRepairJob(FeedQueries queries) {
        this.queries = queries;
    }

    /**
     * Recounts drifted posts. Every 24 hours.
     *
     * @return how many posts were corrected
     */
    @Scheduled(fixedDelayString = "PT24H", initialDelayString = "PT20M")
    @Transactional
    public int repair() {
        int corrected = queries.recountAllEngagement();
        if (corrected > 0) {
            log.warn("Corrected like and comment counts on {} posts", corrected);
        }
        return corrected;
    }
}
