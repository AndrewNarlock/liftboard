package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.util.Objects;
import java.util.UUID;

/**
 * A first place a lifter holds: the top of a gym's all-time board for one lift and tier.
 *
 * @param gymId the gym
 * @param liftType the lift
 * @param tier the board
 */
public record FirstPlace(UUID gymId, LiftType liftType, VerificationStatus tier) {

    /** Checks that every value is present. */
    public FirstPlace {
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(liftType, "liftType");
        Objects.requireNonNull(tier, "tier");
    }
}
