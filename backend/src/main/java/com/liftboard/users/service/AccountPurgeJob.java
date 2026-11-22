package com.liftboard.users.service;

import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.users.repository.UserRepository;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Permanently removes accounts deleted more than 30 days ago (docs/PLAN.md section 7). Deleting the
 * user row cascades to every table that references it. Runs in the worker only.
 */
@Component
@ConditionalOnProperty(name = "liftboard.worker.enabled", havingValue = "true")
public class AccountPurgeJob {

    private static final Logger log = LoggerFactory.getLogger(AccountPurgeJob.class);

    /** How long a deleted account waits before it is purged. */
    public static final Duration RETENTION = Duration.ofDays(30);
    private static final int BATCH = 100;

    private final UserRepository users;
    private final AuditLog audit;
    private final Clock clock;

    /**
     * Creates the job.
     *
     * @param users user records
     * @param audit records each purge
     * @param clock the application clock
     */
    public AccountPurgeJob(UserRepository users, AuditLog audit, Clock clock) {
        this.users = users;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Purges one batch of expired deleted accounts. Runs every hour.
     *
     * @return how many accounts were purged
     */
    @Scheduled(fixedDelayString = "PT1H", initialDelayString = "PT2M")
    @Transactional
    public int purgeExpiredAccounts() {
        List<UUID> ids = users.findIdsDeletedBefore(clock.instant().minus(RETENTION), PageRequest.of(0, BATCH));
        for (UUID id : ids) {
            users.deleteById(id);
            audit.record(AuditEvent.ACCOUNT_PURGED, null, id.toString(), null, Map.of());
        }
        if (!ids.isEmpty()) {
            log.info("Purged {} deleted accounts", ids.size());
        }
        return ids.size();
    }
}
