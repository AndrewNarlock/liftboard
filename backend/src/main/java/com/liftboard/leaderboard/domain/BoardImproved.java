package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: a lifter's best on a gym's all-time board improved (docs/adr/0021). Written by
 * the leaderboard handler after it refreshes the lifter's record, for features that reward the move.
 * Passes and ranks are moments: they are read now, because they cannot be worked out later.
 *
 * @param userId the lifter
 * @param gymId the gym
 * @param liftType the lift
 * @param tier the board
 * @param liftId the lift behind the new best
 * @param passed how many lifters it passed, counted up to the notification limit
 * @param rank the lifter's all-time rank now, or {@code null} if they are hidden from boards
 */
public record BoardImproved(UUID userId, UUID gymId, LiftType liftType, VerificationStatus tier, UUID liftId,
        int passed, Long rank) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "board.improved";

    /** Checks that the required values are present. */
    public BoardImproved {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(liftType, "liftType");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(liftId, "liftId");
    }
}
