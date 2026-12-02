package com.liftboard.users.service;

import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.email.EmailMessage;
import com.liftboard.common.email.Mailer;
import com.liftboard.media.service.UploadService;
import com.liftboard.common.account.AccountDeletedEvent;
import com.liftboard.users.domain.User;
import com.liftboard.users.repository.BodyWeightRepository;
import com.liftboard.users.repository.UserRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Deletes accounts from inside the app, as the App Store requires (docs/PLAN.md section 4,
 * "soft delete, then purge").
 *
 * <p>In one transaction: personal fields are wiped, body-weight history is deleted, and an
 * {@link AccountDeletedEvent} lets other features remove their data (the auth feature deletes
 * sign-in methods and revokes every session). The avatar file is deleted after commit. The remaining
 * row is purged by {@link AccountPurgeJob} after 30 days.
 */
@Service
public class AccountDeletionService {

    private final UserRepository users;
    private final BodyWeightRepository bodyWeights;
    private final UploadService uploads;
    private final ApplicationEventPublisher events;
    private final AuditLog audit;
    private final Mailer mailer;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param users user records
     * @param bodyWeights body-weight history
     * @param uploads deletes the avatar file
     * @param events tells other features about the deletion
     * @param audit records the deletion
     * @param mailer sends the confirmation email
     * @param clock the application clock
     */
    public AccountDeletionService(UserRepository users, BodyWeightRepository bodyWeights, UploadService uploads,
            ApplicationEventPublisher events, AuditLog audit, Mailer mailer, Clock clock) {
        this.users = users;
        this.bodyWeights = bodyWeights;
        this.uploads = uploads;
        this.events = events;
        this.audit = audit;
        this.mailer = mailer;
        this.clock = clock;
    }

    /**
     * Deletes the caller's account.
     *
     * @param userId the caller
     * @param ipAddress the caller's IP address, for the audit log (stored as an HMAC)
     */
    @Transactional
    public void delete(UUID userId, String ipAddress) {
        User user = users.findById(userId).filter(u -> !u.isDeleted()).orElse(null);
        if (user == null) {
            return; // Already deleted: deleting again is not an error.
        }
        Instant now = clock.instant();
        String email = user.email();
        String avatarKey = user.avatarKey();

        bodyWeights.deleteAllForUser(userId);
        user.anonymize(now);
        users.saveAndFlush(user);
        events.publishEvent(new AccountDeletedEvent(userId, now));
        uploads.deleteMediaAfterCommit(avatarKey);
        audit.record(AuditEvent.ACCOUNT_DELETED, userId, userId.toString(), ipAddress, Map.of());
        mailer.send(new EmailMessage(email, "Your LiftBoard account was deleted", """
                Your LiftBoard account and its personal data have been deleted.

                If you did not do this, reply to this email straight away.
                """));
    }
}
