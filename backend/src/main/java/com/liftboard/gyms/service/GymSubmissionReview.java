package com.liftboard.gyms.service;

import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.id.Ids;
import com.liftboard.gyms.domain.GeoPoint;
import com.liftboard.gyms.domain.Gym;
import com.liftboard.gyms.domain.GymSubmission;
import com.liftboard.gyms.domain.ReportReason;
import com.liftboard.gyms.domain.SubmissionKind;
import com.liftboard.gyms.domain.SubmissionStatus;
import com.liftboard.gyms.repository.GymRepository;
import com.liftboard.gyms.repository.GymSubmissionRepository;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The moderator side of gym suggestions and reports (docs/PLAN.md section 5.2, docs/adr/0015).
 * Nothing here checks roles or writes the audit log; the moderation feature does both.
 *
 * <p>Approving a missing gym adds it to the map. Approving a report that the gym closed, is not a
 * gym, or is a duplicate closes it (lifts logged there keep it). Approving a wrong location or wrong
 * details report only marks it done: the moderator fixes the data in OpenStreetMap, and the next
 * import brings the fix in, since an import would overwrite a local edit anyway.
 */
@Service
public class GymSubmissionReview {

    /** Report reasons that close the gym when approved. */
    static final Set<ReportReason> CLOSING_REASONS = EnumSet.of(ReportReason.CLOSED, ReportReason.NOT_A_GYM,
            ReportReason.DUPLICATE);

    private final GymSubmissionRepository submissions;
    private final GymRepository gyms;
    private final GymAreaCache areaCache;
    private final Clock clock;

    /**
     * Creates the service.
     *
     * @param submissions submission records
     * @param gyms gym records
     * @param areaCache cleared when the map changes
     * @param clock the application clock
     */
    public GymSubmissionReview(GymSubmissionRepository submissions, GymRepository gyms, GymAreaCache areaCache,
            Clock clock) {
        this.submissions = submissions;
        this.gyms = gyms;
        this.areaCache = areaCache;
        this.clock = clock;
    }

    /**
     * Lists submissions waiting for a moderator, oldest first.
     *
     * @param limit the most rows
     * @return the submissions, with the reported gym's name for reports
     */
    @Transactional(readOnly = true)
    public List<PendingSubmission> pending(int limit) {
        List<GymSubmission> found = submissions.findByStatusOrderByCreatedAtAsc(SubmissionStatus.PENDING,
                PageRequest.of(0, limit));
        Map<UUID, Gym> named = gyms.findAllById(found.stream().flatMap(s -> s.gymId().stream()).toList()).stream()
                .collect(Collectors.toMap(Gym::id, Function.identity()));
        return found.stream().map(s -> view(s, s.gymId().map(named::get).orElse(null))).toList();
    }

    /**
     * Counts submissions waiting for a moderator.
     *
     * @return the count
     */
    @Transactional(readOnly = true)
    public long pendingCount() {
        return submissions.countByStatus(SubmissionStatus.PENDING);
    }

    /**
     * Approves a submission and changes the map accordingly.
     *
     * @param submissionId the submission
     * @return what changed
     * @throws ApiException {@code NOT_FOUND} if there is no such submission; {@code CONFLICT} if it
     *     was already decided
     */
    @Transactional
    public Decision approve(UUID submissionId) {
        GymSubmission submission = pendingSubmission(submissionId);
        Instant now = clock.instant();
        submission.decide(true, now);
        submissions.save(submission);
        if (submission.kind() == SubmissionKind.NEW_GYM) {
            Gym gym = gyms.save(Gym.fromSuggestion(Ids.newId(clock), submission.name().orElseThrow(),
                    submission.address().orElse(null), submission.position().orElseThrow(), now));
            areaCache.clear();
            return new Decision(submission.id(), submission.userId(), "GYM_ADDED", gym.id());
        }
        UUID gymId = submission.gymId().orElseThrow();
        if (CLOSING_REASONS.contains(submission.reason().orElseThrow())) {
            gyms.findById(gymId).ifPresent(gym -> {
                if (gym.close(now)) {
                    gyms.save(gym);
                    areaCache.clear();
                }
            });
            return new Decision(submission.id(), submission.userId(), "GYM_CLOSED", gymId);
        }
        return new Decision(submission.id(), submission.userId(), "NOTED", gymId);
    }

    /**
     * Rejects a submission; the map does not change.
     *
     * @param submissionId the submission
     * @return the decision
     * @throws ApiException {@code NOT_FOUND} if there is no such submission; {@code CONFLICT} if it
     *     was already decided
     */
    @Transactional
    public Decision reject(UUID submissionId) {
        GymSubmission submission = pendingSubmission(submissionId);
        submission.decide(false, clock.instant());
        submissions.save(submission);
        return new Decision(submission.id(), submission.userId(), "REJECTED", submission.gymId().orElse(null));
    }

    private GymSubmission pendingSubmission(UUID submissionId) {
        GymSubmission submission = submissions.findById(submissionId)
                .orElseThrow(() -> new ApiException(ErrorCode.NOT_FOUND, "No such submission."));
        if (submission.status() != SubmissionStatus.PENDING) {
            throw new ApiException(ErrorCode.CONFLICT, "This submission was already decided.");
        }
        return submission;
    }

    private static PendingSubmission view(GymSubmission s, Gym gym) {
        GeoPoint position = s.position().orElse(gym == null ? null : gym.position());
        return new PendingSubmission(s.id(), s.userId(), s.kind(), s.reason().orElse(null),
                s.gymId().orElse(null), gym == null ? null : gym.name(), s.name().orElse(null),
                s.address().orElse(gym == null ? null : gym.address().orElse(null)),
                position == null ? null : position.latitude(), position == null ? null : position.longitude(),
                s.note().orElse(null), s.createdAt());
    }

    /**
     * A submission waiting for a moderator.
     *
     * @param id the submission
     * @param userId who sent it
     * @param kind a missing gym or a report
     * @param reason what is wrong, for a report
     * @param gymId the reported gym, for a report
     * @param gymName the reported gym's name, for a report
     * @param suggestedName the missing gym's name
     * @param address the missing gym's address, or the reported gym's
     * @param latitude where it is
     * @param longitude where it is
     * @param note the user's note, or {@code null}
     * @param createdAt when it was sent
     */
    public record PendingSubmission(UUID id, UUID userId, SubmissionKind kind, ReportReason reason, UUID gymId,
            String gymName, String suggestedName, String address, Double latitude, Double longitude, String note,
            Instant createdAt) {
    }

    /**
     * What a decision did.
     *
     * @param submissionId the submission
     * @param userId who sent it
     * @param outcome {@code GYM_ADDED}, {@code GYM_CLOSED}, {@code NOTED} or {@code REJECTED}
     * @param gymId the gym added, closed or reported, or {@code null}
     */
    public record Decision(UUID submissionId, UUID userId, String outcome, UUID gymId) {
    }
}
