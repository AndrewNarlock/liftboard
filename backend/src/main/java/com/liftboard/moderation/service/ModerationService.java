package com.liftboard.moderation.service;

import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.email.EmailMessage;
import com.liftboard.common.email.Mailer;
import com.liftboard.common.email.SupportContact;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.text.Text;
import com.liftboard.feed.service.FeedModeration;
import com.liftboard.feed.service.FeedModeration.ModeratedComment;
import com.liftboard.feed.service.FeedModeration.ModeratedPost;
import com.liftboard.gyms.service.GymSubmissionReview;
import com.liftboard.gyms.service.GymSubmissionReview.Decision;
import com.liftboard.lifts.domain.ModeratedLift;
import com.liftboard.lifts.service.LiftModeration;
import com.liftboard.moderation.domain.ReportStatus;
import com.liftboard.moderation.domain.ReportTargetType;
import com.liftboard.moderation.repository.ReportQueries;
import com.liftboard.notifications.domain.ContentKind;
import com.liftboard.notifications.domain.NewNotification;
import com.liftboard.notifications.service.Notifier;
import com.liftboard.users.domain.User;
import com.liftboard.users.service.AccountModeration;
import com.liftboard.users.service.UserAccount;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What moderators do on the admin page (docs/PLAN.md section 5.6, docs/adr/0015). The admin API
 * has already checked the staff token and role.
 *
 * <p>Every action is written to the audit log with the moderator as actor, in the same transaction
 * as the change, so an action and its record are saved together or not at all. Acting on something
 * resolves the open reports on it: hiding, removing, banning or clearing marks them actioned;
 * restoring, keeping or dismissing marks them dismissed, and a dismissal stops automatic hiding of
 * that target from then on, because the moderator's decision is final. Whoever's content was
 * removed gets a notice.
 */
@Service
public class ModerationService {

    /** Longest moderator note. */
    static final int MAX_NOTE = 500;

    private final FeedModeration feed;
    private final LiftModeration lifts;
    private final AccountModeration accounts;
    private final GymSubmissionReview gymSubmissions;
    private final ReportQueries reports;
    private final Notifier notifier;
    private final AuditLog audit;
    private final Mailer mailer;
    private final SupportContact support;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param feed hides and restores posts and comments
     * @param lifts removes and keeps lifts
     * @param accounts bans, unbans and clears profiles
     * @param gymSubmissions decides gym suggestions and reports
     * @param reports resolves reports
     * @param notifier tells people when their content is removed
     * @param audit records every action
     * @param mailer tells a banned person by email
     * @param support named in the ban email, for appeals
     * @param clock the application clock
     */
    public ModerationService(FeedModeration feed, LiftModeration lifts, AccountModeration accounts,
            GymSubmissionReview gymSubmissions, ReportQueries reports, Notifier notifier, AuditLog audit, Mailer mailer,
            SupportContact support, Clock clock) {
        this.feed = feed;
        this.lifts = lifts;
        this.accounts = accounts;
        this.gymSubmissions = gymSubmissions;
        this.reports = reports;
        this.notifier = notifier;
        this.audit = audit;
        this.mailer = mailer;
        this.support = support;
        this.clock = clock;
    }

    /**
     * Hides a post from everyone.
     *
     * @param moderatorId the moderator
     * @param postId the post
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if the post was deleted; {@code CONFLICT} if a moderator
     *     already hid it
     */
    @Transactional
    public void hidePost(UUID moderatorId, UUID postId, String note, String ip) {
        ModeratedPost post = feed.post(postId).orElseThrow(() -> notFound("Post not found."));
        if (!feed.hidePost(postId, FeedModeration.HIDDEN_BY_MODERATOR)) {
            throw conflict("A moderator already hid this post.");
        }
        int resolved = reports.resolve(ReportTargetType.POST, postId, ReportStatus.ACTIONED, clock.instant());
        notifier.notify(NewNotification.contentRemoved(post.authorId(), ContentKind.POST));
        audit.record(AuditEvent.POST_HIDDEN, moderatorId, postId.toString(), ip,
                details(note, resolved, "author", post.authorUsername()));
    }

    /**
     * Makes a hidden post visible again.
     *
     * @param moderatorId the moderator
     * @param postId the post
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if the post was deleted; {@code CONFLICT} if it is not hidden
     */
    @Transactional
    public void restorePost(UUID moderatorId, UUID postId, String note, String ip) {
        ModeratedPost post = feed.post(postId).orElseThrow(() -> notFound("Post not found."));
        if (!feed.restorePost(postId)) {
            throw conflict("This post is not hidden.");
        }
        int resolved = reports.resolve(ReportTargetType.POST, postId, ReportStatus.DISMISSED, clock.instant());
        audit.record(AuditEvent.POST_RESTORED, moderatorId, postId.toString(), ip,
                details(note, resolved, "author", post.authorUsername()));
    }

    /**
     * Hides a comment from everyone.
     *
     * @param moderatorId the moderator
     * @param commentId the comment
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if the comment was deleted; {@code CONFLICT} if a
     *     moderator already hid it
     */
    @Transactional
    public void hideComment(UUID moderatorId, UUID commentId, String note, String ip) {
        ModeratedComment comment = feed.comment(commentId).orElseThrow(() -> notFound("Comment not found."));
        if (!feed.hideComment(commentId, FeedModeration.HIDDEN_BY_MODERATOR)) {
            throw conflict("A moderator already hid this comment.");
        }
        int resolved = reports.resolve(ReportTargetType.COMMENT, commentId, ReportStatus.ACTIONED, clock.instant());
        notifier.notify(NewNotification.contentRemoved(comment.authorId(), ContentKind.COMMENT));
        audit.record(AuditEvent.COMMENT_HIDDEN, moderatorId, commentId.toString(), ip,
                details(note, resolved, "author", comment.authorUsername()));
    }

    /**
     * Makes a hidden comment visible again.
     *
     * @param moderatorId the moderator
     * @param commentId the comment
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if the comment was deleted; {@code CONFLICT} if it is
     *     not hidden
     */
    @Transactional
    public void restoreComment(UUID moderatorId, UUID commentId, String note, String ip) {
        ModeratedComment comment = feed.comment(commentId).orElseThrow(() -> notFound("Comment not found."));
        if (!feed.restoreComment(commentId)) {
            throw conflict("This comment is not hidden.");
        }
        int resolved = reports.resolve(ReportTargetType.COMMENT, commentId, ReportStatus.DISMISSED, clock.instant());
        audit.record(AuditEvent.COMMENT_RESTORED, moderatorId, commentId.toString(), ip,
                details(note, resolved, "author", comment.authorUsername()));
    }

    /**
     * Removes a lift from every board (for example a fake one) by deleting it.
     *
     * @param moderatorId the moderator
     * @param liftId the lift
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if there is no such lift
     */
    @Transactional
    public void removeLift(UUID moderatorId, UUID liftId, String note, String ip) {
        ModeratedLift lift = lifts.remove(liftId);
        int resolved = reports.resolve(ReportTargetType.LIFT, liftId, ReportStatus.ACTIONED, clock.instant());
        notifier.notify(NewNotification.contentRemoved(lift.userId(), ContentKind.LIFT));
        Map<String, Object> details = details(note, resolved, "lifter", lift.username());
        // The lift row is gone, so the audit entry keeps what it was.
        details.put("gym", lift.gymName());
        details.put("lift", lift.liftType().name());
        details.put("weightKg", lift.weightKg().toPlainString());
        details.put("reps", lift.reps());
        audit.record(AuditEvent.LIFT_REMOVED, moderatorId, liftId.toString(), ip, details);
    }

    /**
     * Keeps a flagged or reported lift: it leaves the flagged queue and its reports are dismissed.
     *
     * @param moderatorId the moderator
     * @param liftId the lift
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if there is no such lift
     */
    @Transactional
    public void keepLift(UUID moderatorId, UUID liftId, String note, String ip) {
        ModeratedLift lift = lifts.find(liftId).orElseThrow(() -> notFound("Lift not found."));
        lifts.keep(liftId);
        int resolved = reports.resolve(ReportTargetType.LIFT, liftId, ReportStatus.DISMISSED, clock.instant());
        audit.record(AuditEvent.LIFT_KEPT, moderatorId, liftId.toString(), ip,
                details(note, resolved, "lifter", lift.username()));
    }

    /**
     * Bans an account: its sessions end at once and everything it made is hidden until the ban is
     * lifted. The person is told by email.
     *
     * @param moderatorId the moderator
     * @param userId the account
     * @param reason the moderator's note, required, never shown to other users
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if there is no such account; {@code VALIDATION_FAILED}
     *     for a missing or long reason, or banning oneself; {@code CONFLICT} if it is already banned
     */
    @Transactional
    public void ban(UUID moderatorId, UUID userId, String reason, String ip) {
        String cleaned = Text.multiLine(reason);
        if (cleaned == null || cleaned.length() > User.MAX_BAN_REASON) {
            throw invalid("reason", "write why, in at most " + User.MAX_BAN_REASON + " characters");
        }
        if (userId.equals(moderatorId)) {
            throw invalid("userId", "you cannot ban yourself");
        }
        UserAccount banned = accounts.ban(userId, cleaned).orElseThrow(() -> conflict("This account is already banned."));
        int resolved = reports.resolve(ReportTargetType.USER, userId, ReportStatus.ACTIONED, clock.instant());
        audit.record(AuditEvent.USER_BANNED, moderatorId, userId.toString(), ip,
                details(cleaned, resolved, "username", banned.username()));
        mailer.send(new EmailMessage(banned.email(), "Your LiftBoard account has been suspended", """
                Your LiftBoard account has been suspended because it broke the community rules.

                While it is suspended you cannot sign in, and your profile, posts and lifts are hidden.
                If you think this is a mistake, write to %s and say why. This address does not
                read replies.
                """.formatted(support.email())));
    }

    /**
     * Lifts a ban. Everything the account made becomes visible again; the person signs in again.
     *
     * @param moderatorId the moderator
     * @param userId the account
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if there is no such account; {@code CONFLICT} if it is
     *     not banned
     */
    @Transactional
    public void unban(UUID moderatorId, UUID userId, String note, String ip) {
        if (!accounts.unban(userId)) {
            throw conflict("This account is not banned.");
        }
        audit.record(AuditEvent.USER_UNBANNED, moderatorId, userId.toString(), ip, details(note, 0, null, null));
    }

    /**
     * Clears an account's display name, bio and photo.
     *
     * @param moderatorId the moderator
     * @param userId the account
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if there is no such account
     */
    @Transactional
    public void clearProfile(UUID moderatorId, UUID userId, String note, String ip) {
        accounts.clearProfile(userId);
        int resolved = reports.resolve(ReportTargetType.USER, userId, ReportStatus.ACTIONED, clock.instant());
        notifier.notify(NewNotification.contentRemoved(userId, ContentKind.PROFILE));
        audit.record(AuditEvent.PROFILE_CLEARED, moderatorId, userId.toString(), ip, details(note, resolved, null, null));
    }

    /**
     * Keeps something as it is and closes its reports. A post or comment hidden automatically by
     * reports becomes visible again, and reports can no longer hide it automatically.
     *
     * @param moderatorId the moderator
     * @param type what kind of target
     * @param targetId the target
     * @param note an optional note for the audit log
     * @param ip the moderator's IP address
     * @throws ApiException {@code NOT_FOUND} if it has no open reports
     */
    @Transactional
    public void dismissReports(UUID moderatorId, ReportTargetType type, UUID targetId, String note, String ip) {
        Instant now = clock.instant();
        if (reports.openReporters(type, targetId) == 0) {
            throw notFound("There are no open reports on this.");
        }
        boolean restored = false;
        if (type == ReportTargetType.POST) {
            restored = feed.post(targetId).filter(p -> FeedModeration.HIDDEN_BY_REPORTS.equals(p.hiddenReason()))
                    .map(p -> feed.restorePost(targetId)).orElse(false);
        } else if (type == ReportTargetType.COMMENT) {
            restored = feed.comment(targetId).filter(c -> FeedModeration.HIDDEN_BY_REPORTS.equals(c.hiddenReason()))
                    .map(c -> feed.restoreComment(targetId)).orElse(false);
        }
        int resolved = reports.resolve(type, targetId, ReportStatus.DISMISSED, now);
        Map<String, Object> details = details(note, resolved, null, null);
        details.put("type", type.name());
        details.put("restored", restored);
        audit.record(AuditEvent.REPORTS_DISMISSED, moderatorId, targetId.toString(), ip, details);
    }

    /**
     * Approves a gym suggestion or report.
     *
     * @param moderatorId the moderator
     * @param submissionId the submission
     * @param ip the moderator's IP address
     * @return what changed on the map
     * @throws ApiException {@code NOT_FOUND} if there is no such submission; {@code CONFLICT} if it
     *     was already decided
     */
    @Transactional
    public Decision approveGymSubmission(UUID moderatorId, UUID submissionId, String ip) {
        Decision decision = gymSubmissions.approve(submissionId);
        audit.record(AuditEvent.GYM_SUBMISSION_APPROVED, moderatorId, submissionId.toString(), ip,
                gymDetails(decision));
        return decision;
    }

    /**
     * Rejects a gym suggestion or report.
     *
     * @param moderatorId the moderator
     * @param submissionId the submission
     * @param ip the moderator's IP address
     * @return the decision
     * @throws ApiException {@code NOT_FOUND} if there is no such submission; {@code CONFLICT} if it
     *     was already decided
     */
    @Transactional
    public Decision rejectGymSubmission(UUID moderatorId, UUID submissionId, String ip) {
        Decision decision = gymSubmissions.reject(submissionId);
        audit.record(AuditEvent.GYM_SUBMISSION_REJECTED, moderatorId, submissionId.toString(), ip,
                gymDetails(decision));
        return decision;
    }

    private static Map<String, Object> gymDetails(Decision decision) {
        Map<String, Object> details = new HashMap<>();
        details.put("outcome", decision.outcome());
        if (decision.gymId() != null) {
            details.put("gymId", decision.gymId().toString());
        }
        return details;
    }

    private static Map<String, Object> details(String note, int resolved, String whoKey, String who) {
        String cleaned = Text.multiLine(note);
        if (cleaned != null && cleaned.length() > MAX_NOTE) {
            throw invalid("note", "must be at most " + MAX_NOTE + " characters");
        }
        Map<String, Object> details = new HashMap<>();
        if (cleaned != null) {
            details.put("note", cleaned);
        }
        if (resolved > 0) {
            details.put("reportsResolved", resolved);
        }
        if (whoKey != null && who != null) {
            details.put(whoKey, who);
        }
        return details;
    }

    private static ApiException notFound(String message) {
        return new ApiException(ErrorCode.NOT_FOUND, message);
    }

    private static ApiException conflict(String message) {
        return new ApiException(ErrorCode.CONFLICT, message);
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The action was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
