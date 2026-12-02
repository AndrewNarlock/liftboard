package com.liftboard.moderation.service;

import com.liftboard.common.audit.AuditEvent;
import com.liftboard.common.audit.AuditLog;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.common.text.Text;
import com.liftboard.feed.service.FeedModeration;
import com.liftboard.lifts.service.LiftModeration;
import com.liftboard.moderation.domain.ModerationRules;
import com.liftboard.moderation.domain.ReportReason;
import com.liftboard.moderation.domain.ReportTargetType;
import com.liftboard.moderation.repository.ReportQueries;
import com.liftboard.users.service.UserAccount;
import com.liftboard.users.service.UserAccounts;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reports from users (docs/PLAN.md section 5.6, docs/adr/0015): a report button on every post,
 * comment, profile and lift.
 *
 * <p>A post, comment or lift can be reported only by someone who can see it; a profile by anyone
 * who knows the username, even across a block, so someone who blocked a harasser can still report
 * them. Reporting the same thing twice changes nothing and gets the same answer. When three
 * different people have reported a post or comment, it is hidden until a moderator looks, unless a
 * moderator already looked and kept it.
 */
@Service
public class ReportService {

    /** Reports one account may send in a day. */
    static final RateLimit REPORTS_PER_DAY = new RateLimit("report-user", 30, Duration.ofDays(1));

    private final ReportQueries reports;
    private final FeedModeration feed;
    private final LiftModeration lifts;
    private final UserAccounts accounts;
    private final RateLimiter rateLimiter;
    private final AuditLog audit;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param reports report records
     * @param feed finds reportable posts and comments, and hides them
     * @param lifts finds reportable lifts
     * @param accounts finds reportable profiles
     * @param rateLimiter the daily limit
     * @param audit records automatic hiding
     * @param clock the application clock
     */
    public ReportService(ReportQueries reports, FeedModeration feed, LiftModeration lifts, UserAccounts accounts,
            RateLimiter rateLimiter, AuditLog audit, Clock clock) {
        this.reports = reports;
        this.feed = feed;
        this.lifts = lifts;
        this.accounts = accounts;
        this.rateLimiter = rateLimiter;
        this.audit = audit;
        this.clock = clock;
    }

    /**
     * Reports something.
     *
     * @param reporterId the caller
     * @param type what kind of thing
     * @param targetId the post, comment or lift; {@code null} for a profile
     * @param username the profile's username; {@code null} for anything else
     * @param reason why
     * @param details an optional note for the moderator
     * @throws ApiException {@code NOT_FOUND} if the caller cannot see the target;
     *     {@code VALIDATION_FAILED} for a missing target, one's own content, or a note that is too
     *     long; {@code RATE_LIMITED} past the daily limit
     */
    @Transactional
    public void report(UUID reporterId, ReportTargetType type, UUID targetId, String username, ReportReason reason,
            String details) {
        String note = Text.multiLine(details);
        if (note != null && note.length() > ModerationRules.MAX_REPORT_DETAILS) {
            throw invalid("details", "must be at most " + ModerationRules.MAX_REPORT_DETAILS + " characters");
        }
        Target target = resolve(reporterId, type, targetId, username);
        if (target.ownerId().equals(reporterId)) {
            throw invalid(type == ReportTargetType.USER ? "username" : "targetId", "you cannot report yourself");
        }
        rateLimiter.consume(REPORTS_PER_DAY, reporterId.toString());
        boolean saved = reports.insert(Ids.newId(clock), reporterId, type, target.id(), target.ownerId(), reason, note,
                clock.instant());
        if (saved) {
            hideIfReportedEnough(type, target.id());
        }
    }

    private void hideIfReportedEnough(ReportTargetType type, UUID targetId) {
        int reporters = reports.openReporters(type, targetId);
        if (!ModerationRules.shouldAutoHide(type, reporters, reports.wasDismissed(type, targetId))) {
            return;
        }
        boolean hidden = type == ReportTargetType.POST
                ? feed.hidePost(targetId, FeedModeration.HIDDEN_BY_REPORTS)
                : feed.hideComment(targetId, FeedModeration.HIDDEN_BY_REPORTS);
        if (hidden) {
            audit.record(AuditEvent.CONTENT_AUTO_HIDDEN, null, targetId.toString(), null,
                    Map.of("type", type.name(), "reporters", reporters));
        }
    }

    private Target resolve(UUID reporterId, ReportTargetType type, UUID targetId, String username) {
        if (type == ReportTargetType.USER) {
            if (username == null || username.isBlank()) {
                throw invalid("username", "is required to report a profile");
            }
            UserAccount account = accounts.findLiveByUsername(username.strip()).filter(a -> !a.banned())
                    .orElseThrow(() -> notFound("No such user."));
            return new Target(account.id(), account.id());
        }
        if (targetId == null) {
            throw invalid("targetId", "is required");
        }
        Optional<UUID> owner = switch (type) {
            case POST -> feed.reportablePostAuthor(reporterId, targetId);
            case COMMENT -> feed.reportableCommentAuthor(reporterId, targetId);
            case LIFT -> lifts.reportableOwner(reporterId, targetId).or(() -> ownLift(reporterId, targetId));
            case USER -> throw new IllegalStateException("handled above");
        };
        return new Target(targetId, owner.orElseThrow(() -> notFound("Not found.")));
    }

    /** Lets "you cannot report yourself" come back for one's own lift instead of a 404. */
    private Optional<UUID> ownLift(UUID reporterId, UUID liftId) {
        return lifts.find(liftId).filter(l -> l.userId().equals(reporterId)).map(l -> reporterId);
    }

    private static ApiException invalid(String field, String message) {
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The report was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }

    private static ApiException notFound(String message) {
        return new ApiException(ErrorCode.NOT_FOUND, message);
    }

    /** A resolved target: its id and whose it is. */
    private record Target(UUID id, UUID ownerId) {
    }
}
