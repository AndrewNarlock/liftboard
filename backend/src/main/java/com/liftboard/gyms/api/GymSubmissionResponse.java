package com.liftboard.gyms.api;

import com.liftboard.gyms.domain.SubmissionKind;
import com.liftboard.gyms.domain.SubmissionStatus;
import com.liftboard.gyms.service.GymViews.SubmissionReceipt;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * A submission waiting for a moderator.
 *
 * @param id the submission
 * @param kind a missing gym or a report
 * @param status where it is in review
 * @param createdAt when it was sent
 */
@Schema(name = "GymSubmission")
public record GymSubmissionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SubmissionKind kind,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SubmissionStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant createdAt) {

    static GymSubmissionResponse from(SubmissionReceipt r) {
        return new GymSubmissionResponse(r.id(), r.kind(), r.status(), r.createdAt());
    }
}
