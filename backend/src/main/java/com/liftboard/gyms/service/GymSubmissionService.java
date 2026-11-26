package com.liftboard.gyms.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.error.FieldViolation;
import com.liftboard.common.id.Ids;
import com.liftboard.common.ratelimit.RateLimit;
import com.liftboard.common.ratelimit.RateLimiter;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.GymSubmission;
import com.liftboard.gyms.domain.ReportReason;
import com.liftboard.gyms.repository.GymRepository;
import com.liftboard.gyms.repository.GymSubmissionRepository;
import com.liftboard.gyms.service.GymViews.SubmissionReceipt;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Takes what users send about gyms: missing gyms and reports of problems. Each one waits for a
 * moderator; nothing on the map changes until then.
 */
@Service
public class GymSubmissionService {

    /** Ten submissions a day is generous for honest users and keeps the review queue clean. */
    static final RateLimit SUBMISSIONS_PER_USER = new RateLimit("gym-submission-user", 10, Duration.ofDays(1));

    private final GymSubmissionRepository submissions;
    private final GymRepository gyms;
    private final RateLimiter rateLimiter;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param submissions submission records
     * @param gyms to check that a reported gym exists
     * @param rateLimiter limits how much one user can send
     * @param clock the application clock
     */
    public GymSubmissionService(GymSubmissionRepository submissions, GymRepository gyms, RateLimiter rateLimiter,
            Clock clock) {
        this.submissions = submissions;
        this.gyms = gyms;
        this.rateLimiter = rateLimiter;
        this.clock = clock;
    }

    /**
     * Records a gym that is missing from the map.
     *
     * @param userId the caller
     * @param name the gym's name
     * @param address its address, or {@code null}
     * @param latitude where it is
     * @param longitude where it is
     * @param note anything else for the moderator, or {@code null}
     * @return the pending submission
     * @throws ApiException {@code VALIDATION_FAILED} for a value out of range; {@code RATE_LIMITED}
     *     after too many submissions
     */
    @Transactional
    public SubmissionReceipt suggest(UUID userId, String name, String address, double latitude, double longitude,
            String note) {
        rateLimiter.consume(SUBMISSIONS_PER_USER, userId.toString());
        GymSubmission submission;
        try {
            submission = GymSubmission.newGym(Ids.newId(clock), userId, name, address,
                    new GeoPoint(latitude, longitude), note, clock.instant());
        } catch (IllegalArgumentException e) {
            throw invalid(e);
        }
        return receipt(submissions.save(submission));
    }

    /**
     * Records a problem with a gym. Reporting the same problem again while the first report is
     * still open changes nothing and answers the same way.
     *
     * @param userId the caller
     * @param gymId the gym
     * @param reason what is wrong
     * @param note details, or {@code null}
     * @throws ApiException {@code NOT_FOUND} if there is no such gym; {@code VALIDATION_FAILED} for
     *     a note that is too long; {@code RATE_LIMITED} after too many submissions
     */
    @Transactional
    public void report(UUID userId, UUID gymId, ReportReason reason, String note) {
        Objects.requireNonNull(reason, "reason");
        if (!gyms.existsById(gymId)) {
            throw new ApiException(ErrorCode.NOT_FOUND, "Gym not found.");
        }
        if (submissions.hasOpenReport(userId, gymId, reason)) {
            return;
        }
        rateLimiter.consume(SUBMISSIONS_PER_USER, userId.toString());
        try {
            submissions.save(GymSubmission.report(Ids.newId(clock), userId, gymId, reason, note, clock.instant()));
        } catch (IllegalArgumentException e) {
            throw invalid(e);
        }
    }

    private static SubmissionReceipt receipt(GymSubmission s) {
        return new SubmissionReceipt(s.id(), s.kind(), s.status(), s.createdAt());
    }

    private static ApiException invalid(IllegalArgumentException e) {
        String message = e.getMessage();
        String field = message.substring(0, message.indexOf(' '));
        return new ApiException(ErrorCode.VALIDATION_FAILED, "The submission was not accepted.",
                List.of(new FieldViolation(field, message)), null);
    }
}
