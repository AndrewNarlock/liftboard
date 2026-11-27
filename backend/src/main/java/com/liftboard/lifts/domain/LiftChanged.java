package com.liftboard.lifts.domain;

import java.util.Objects;
import java.util.UUID;

/**
 * Outbox payload: a lifter's lifts for one gym, lift and tier changed (a lift was logged, deleted,
 * or later moved between boards), so anything derived from them must be recomputed. It names the
 * slice, not the lift, so handling it twice or out of order still gives the right answer.
 *
 * @param userId the lifter
 * @param gymId the gym
 * @param liftType the lift
 * @param verificationStatus the board
 */
public record LiftChanged(UUID userId, UUID gymId, LiftType liftType, VerificationStatus verificationStatus) {

    /** The outbox event type. */
    public static final String EVENT_TYPE = "lift.changed";

    /** Checks that every value is present. */
    public LiftChanged {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(liftType, "liftType");
        Objects.requireNonNull(verificationStatus, "verificationStatus");
    }
}
