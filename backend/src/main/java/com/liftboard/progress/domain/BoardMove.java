package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.util.Objects;
import java.util.UUID;

/**
 * A lifter's best on a gym's all-time board just improved.
 *
 * @param liftId the lift behind the new best
 * @param gymId the gym
 * @param liftType the lift
 * @param tier the board
 * @param passed how many lifters it passed (counted up to a limit)
 * @param rank the lifter's all-time rank now, or {@code null} if they are hidden from boards
 */
public record BoardMove(UUID liftId, UUID gymId, LiftType liftType, VerificationStatus tier, int passed, Long rank) {

    /** Checks the values. */
    public BoardMove {
        Objects.requireNonNull(liftId, "liftId");
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(liftType, "liftType");
        Objects.requireNonNull(tier, "tier");
    }

    /** @return {@code true} if the lifter is now first and passed someone to get there */
    public boolean tookFirst() {
        return rank != null && rank == 1 && passed > 0;
    }

    /** @return the key for the first-place cooldown: one per gym, lift and board */
    public String boardKey() {
        return gymId + ":" + liftType + ":" + tier;
    }
}
