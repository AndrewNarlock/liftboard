package com.liftboard.progress.service;

import com.liftboard.progress.domain.Achievement.Scope;
import com.liftboard.progress.repository.ProgressQueries;
import com.liftboard.progress.service.ProgressEngine.Check;
import java.time.Clock;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * The progress jobs, run by the worker only (docs/adr/0021): the backfill, which quietly checks
 * accounts that existed before this feature or before a rules change, and the daily King of the
 * Hill check. Each account runs in its own transaction, so one failure does not stop the rest.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class ProgressJobs {

    private static final Logger log = LoggerFactory.getLogger(ProgressJobs.class);

    private final ProgressQueries queries;
    private final ProgressEngine engine;
    private final ProgressProperties properties;
    private final Clock clock;

    /**
     * Creates the jobs.
     *
     * @param queries finds the accounts to check
     * @param engine checks one account
     * @param properties batch size and the King of the Hill period
     * @param clock the application clock
     */
    public ProgressJobs(ProgressQueries queries, ProgressEngine engine, ProgressProperties properties, Clock clock) {
        this.queries = queries;
        this.engine = engine;
        this.properties = properties;
        this.clock = clock;
    }

    /**
     * Checks one batch of accounts that need a backfill. Every 5 minutes, until none are left.
     *
     * @return how many accounts were checked
     */
    @Scheduled(fixedDelayString = "PT5M", initialDelayString = "PT1M")
    public int backfill() {
        List<UUID> due = queries.needingBackfill(ProgressEngine.RULES_VERSION, properties.backfillBatch());
        int done = 0;
        for (UUID userId : due) {
            try {
                engine.run(userId, Check.forBackfill());
                done++;
            } catch (RuntimeException e) {
                log.warn("Progress backfill failed for one account", e);
            }
        }
        if (done > 0) {
            log.info("Progress backfill checked {} accounts", done);
        }
        return done;
    }

    /**
     * Awards King of the Hill to lifters who have held a first place long enough. Every 24 hours.
     *
     * @return how many lifters were checked
     */
    @Scheduled(fixedDelayString = "PT24H", initialDelayString = "PT35M")
    public int kingOfTheHill() {
        List<UUID> due = queries.kingOfTheHillCandidates(clock.instant().minus(properties.kingOfTheHill()),
                properties.backfillBatch());
        int done = 0;
        for (UUID userId : due) {
            try {
                engine.run(userId, Check.of(EnumSet.of(Scope.BOARDS)));
                done++;
            } catch (RuntimeException e) {
                log.warn("King of the Hill check failed for one account", e);
            }
        }
        return done;
    }
}
