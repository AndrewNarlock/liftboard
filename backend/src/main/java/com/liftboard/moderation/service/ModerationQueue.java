package com.liftboard.moderation.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.pagination.KeysetCursor;
import com.liftboard.feed.service.FeedModeration;
import com.liftboard.feed.service.FeedModeration.ModeratedComment;
import com.liftboard.feed.service.FeedModeration.ModeratedPost;
import com.liftboard.gyms.service.GymSubmissionReview;
import com.liftboard.gyms.service.GymSubmissionReview.PendingSubmission;
import com.liftboard.lifts.domain.ModeratedLift;
import com.liftboard.lifts.service.LiftModeration;
import com.liftboard.moderation.domain.ModerationRules;
import com.liftboard.moderation.domain.ReportTargetType;
import com.liftboard.moderation.repository.ReportQueries;
import com.liftboard.moderation.domain.AuditEntry;
import com.liftboard.moderation.domain.OpenCase;
import com.liftboard.moderation.repository.ReportQueries.OpenSummary;
import com.liftboard.moderation.domain.ReportEntry;
import com.liftboard.users.service.AccountModeration;
import com.liftboard.users.service.AccountModeration.ModeratedAccount;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * What the admin page reads (docs/PLAN.md section 5.6, docs/adr/0015): the report queue, one report
 * case in full, flagged lifts, gym submissions, accounts and the audit log. Read-only. Lists are
 * short (a moderator works through them from the top), so details are loaded per row.
 */
@Service
public class ModerationQueue {

    /** The most rows any admin list returns. */
    public static final int MAX_ROWS = 100;
    private static final int PREVIEW_LENGTH = 160;
    private static final String AUDIT_CURSOR = "au";
    private static final String FLAGGED_CURSOR = "fl";

    private final ReportQueries reports;
    private final FeedModeration feed;
    private final LiftModeration lifts;
    private final AccountModeration accounts;
    private final GymSubmissionReview gymSubmissions;

    /**
     * Creates the service.
     *
     * @param reports reports and the audit log
     * @param feed posts and comments
     * @param lifts lifts
     * @param accounts accounts
     * @param gymSubmissions gym submissions
     */
    public ModerationQueue(ReportQueries reports, FeedModeration feed, LiftModeration lifts,
            AccountModeration accounts, GymSubmissionReview gymSubmissions) {
        this.reports = reports;
        this.feed = feed;
        this.lifts = lifts;
        this.accounts = accounts;
        this.gymSubmissions = gymSubmissions;
    }

    /**
     * Counts what waits for a moderator.
     *
     * @return the counts and the oldest open report
     */
    @Transactional(readOnly = true)
    public Overview overview() {
        OpenSummary open = reports.openSummary();
        return new Overview(open.open(), open.oldest(), ModerationRules.RESPONSE_TARGET_HOURS, lifts.flaggedCount(),
                gymSubmissions.pendingCount());
    }

    /**
     * Lists targets with open reports, the longest-waiting first, each with a short preview.
     *
     * @param limit the most targets, 1 to {@value #MAX_ROWS}
     * @return the cases
     */
    @Transactional(readOnly = true)
    public List<QueueItem> openCases(int limit) {
        return reports.openCases(checkLimit(limit)).stream().map(c -> new QueueItem(c, preview(c))).toList();
    }

    /**
     * Reads one target with every report on it, its owner and the audit history.
     *
     * @param type what kind of target
     * @param targetId the target
     * @return the case
     * @throws ApiException {@code NOT_FOUND} if it was never reported
     */
    @Transactional(readOnly = true)
    public ReportCase reportCase(ReportTargetType type, UUID targetId) {
        List<ReportEntry> rows = reports.reportsOn(type, targetId);
        if (rows.isEmpty()) {
            throw new ApiException(ErrorCode.NOT_FOUND, "Nothing reported with that id.");
        }
        ModeratedPost post = null;
        ModeratedComment comment = null;
        ModeratedLift lift = null;
        UUID ownerId = null;
        switch (type) {
            case POST -> {
                post = feed.post(targetId).orElse(null);
                ownerId = post == null ? null : post.authorId();
            }
            case COMMENT -> {
                comment = feed.comment(targetId).orElse(null);
                ownerId = comment == null ? null : comment.authorId();
            }
            case LIFT -> {
                lift = lifts.find(targetId).orElse(null);
                ownerId = lift == null ? null : lift.userId();
            }
            case USER -> ownerId = targetId;
        }
        ModeratedAccount owner = ownerId == null ? null : accounts.find(ownerId).orElse(null);
        int priorActions = owner == null ? 0 : reports.actionedTargetsOf(owner.id());
        return new ReportCase(type, targetId, rows, post, comment, lift, owner, priorActions,
                reports.auditFor(targetId.toString(), MAX_ROWS));
    }

    /**
     * Lists lifts flagged as logged far from their gym that no moderator has checked, newest first.
     *
     * @param cursor where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return one page
     */
    @Transactional(readOnly = true)
    public FlaggedPage flaggedLifts(String cursor, int limit) {
        int rows = checkLimit(limit);
        List<ModeratedLift> found = lifts.flagged(decode(FLAGGED_CURSOR, cursor), rows + 1);
        boolean more = found.size() > rows;
        List<ModeratedLift> page = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(FLAGGED_CURSOR, page.getLast().createdAt(), page.getLast().id()).encode()
                : null;
        return new FlaggedPage(page, next);
    }

    /**
     * Lists gym suggestions and reports waiting for a moderator, oldest first.
     *
     * @param limit the most rows
     * @return the submissions
     */
    @Transactional(readOnly = true)
    public List<PendingSubmission> gymSubmissions(int limit) {
        return gymSubmissions.pending(checkLimit(limit));
    }

    /**
     * Finds accounts by the start of their username, banned or not.
     *
     * @param prefix the start of a username
     * @return at most 20 accounts
     */
    @Transactional(readOnly = true)
    public List<ModeratedAccount> searchAccounts(String prefix) {
        return accounts.search(prefix);
    }

    /**
     * Reads one account with the reports about it and its audit history.
     *
     * @param userId the account
     * @return the account
     * @throws ApiException {@code NOT_FOUND} if there is no live account with that id
     */
    @Transactional(readOnly = true)
    public AccountCase account(UUID userId) {
        ModeratedAccount account = accounts.find(userId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No such user."));
        return new AccountCase(account, reports.reportsOn(ReportTargetType.USER, userId),
                reports.actionedTargetsOf(userId), reports.auditFor(userId.toString(), MAX_ROWS));
    }

    /**
     * Reads a page of the audit log, newest first.
     *
     * @param cursor where the previous page ended, or {@code null}
     * @param limit the most rows
     * @return one page
     */
    @Transactional(readOnly = true)
    public AuditPage auditLog(String cursor, int limit) {
        int rows = checkLimit(limit);
        List<AuditEntry> found = reports.auditLog(decode(AUDIT_CURSOR, cursor), rows + 1);
        boolean more = found.size() > rows;
        List<AuditEntry> page = more ? found.subList(0, rows) : found;
        String next = more ? new KeysetCursor(AUDIT_CURSOR, page.getLast().createdAt(), page.getLast().id()).encode()
                : null;
        return new AuditPage(page, next);
    }

    private String preview(OpenCase c) {
        return switch (c.type()) {
            case POST -> feed.post(c.targetId())
                    .map(p -> (p.body() == null ? "" : p.body()) + (p.photoUrl() == null ? "" : " [photo]")
                            + (p.liftType() == null ? "" : " [" + p.liftType() + " " + p.weightKg() + " kg x " + p.reps() + "]"))
                    .map(ModerationQueue::shorten).orElse("(deleted)");
            case COMMENT -> feed.comment(c.targetId()).map(ModeratedComment::body).map(ModerationQueue::shorten)
                    .orElse("(deleted)");
            case LIFT -> lifts.find(c.targetId())
                    .map(l -> l.liftType() + " " + l.weightKg().toPlainString() + " kg x " + l.reps() + " at "
                            + l.gymName())
                    .orElse("(deleted)");
            case USER -> accounts.find(c.targetId())
                    .map(a -> shorten((a.displayName() == null ? "" : a.displayName() + ": ")
                            + (a.bio() == null ? "" : a.bio())))
                    .orElse("(deleted)");
        };
    }

    private static String shorten(String text) {
        String oneLine = text.replaceAll("\\s+", " ").strip();
        return oneLine.length() <= PREVIEW_LENGTH ? oneLine : oneLine.substring(0, PREVIEW_LENGTH - 1) + "…";
    }

    private static int checkLimit(int limit) {
        if (limit < 1 || limit > MAX_ROWS) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                    List.of(new FieldViolation("limit", "must be between 1 and " + MAX_ROWS)), null);
        }
        return limit;
    }

    private static KeysetCursor decode(String kind, String cursor) {
        try {
            return KeysetCursor.decodeOptional(kind, cursor);
        } catch (IllegalArgumentException e) {
            throw new ApiException(ErrorCode.VALIDATION_FAILED, "The request was not accepted.",
                    List.of(new FieldViolation("cursor", "is not valid")), null);
        }
    }

    /**
     * What waits for a moderator.
     *
     * @param openReports open reports
     * @param oldestOpenReportAt when the oldest open report came in, or {@code null}
     * @param responseTargetHours the response time to aim for
     * @param flaggedLifts flagged lifts not yet checked
     * @param pendingGymSubmissions gym suggestions and reports waiting
     */
    public record Overview(long openReports, Instant oldestOpenReportAt, long responseTargetHours, long flaggedLifts,
            long pendingGymSubmissions) {
    }

    /**
     * A target with open reports, in the queue.
     *
     * @param summary the reports on it
     * @param preview a short preview of the target, or {@code (deleted)}
     */
    public record QueueItem(OpenCase summary, String preview) {
    }

    /**
     * A reported target in full. Exactly one of post, comment and lift is set for those types, unless
     * the target was deleted; for a profile, the owner is the target.
     *
     * @param type what kind of target
     * @param targetId the target
     * @param reports every report on it, newest first
     * @param post the post, for a post
     * @param comment the comment, for a comment
     * @param lift the lift, for a lift
     * @param owner whose it is, or {@code null} if deleted
     * @param ownerPriorActions how many of the owner's things moderators acted on before
     * @param history audit entries about the target, newest first
     */
    public record ReportCase(ReportTargetType type, UUID targetId, List<ReportEntry> reports, ModeratedPost post,
            ModeratedComment comment, ModeratedLift lift, ModeratedAccount owner, int ownerPriorActions,
            List<AuditEntry> history) {
    }

    /**
     * One page of flagged lifts.
     *
     * @param lifts newest first
     * @param nextCursor for the next page, or {@code null}
     */
    public record FlaggedPage(List<ModeratedLift> lifts, String nextCursor) {
    }

    /**
     * An account in full.
     *
     * @param account the account
     * @param reports reports about the profile, newest first
     * @param priorActions how many of its things moderators acted on
     * @param history audit entries about it, newest first
     */
    public record AccountCase(ModeratedAccount account, List<ReportEntry> reports, int priorActions,
            List<AuditEntry> history) {
    }

    /**
     * One page of the audit log.
     *
     * @param entries newest first
     * @param nextCursor for the next page, or {@code null}
     */
    public record AuditPage(List<AuditEntry> entries, String nextCursor) {
    }
}
