package com.liftboard.leaderboard.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A lifter's best for one gym, lift and tier, as the all-time board ranks it: heavier weight first,
 * then more reps, then the earlier lift, then the lower user id (docs/adr/0020).
 *
 * @param liftId the best lift
 * @param scoreKg the weight lifted
 * @param reps the reps
 * @param achievedAt when it was lifted
 */
public record SliceBest(UUID liftId, BigDecimal scoreKg, int reps, Instant achievedAt) {

    /** Checks that every value is present. */
    public SliceBest {
        Objects.requireNonNull(liftId, "liftId");
        Objects.requireNonNull(scoreKg, "scoreKg");
        Objects.requireNonNull(achievedAt, "achievedAt");
    }

    /**
     * Returns whether this best, the lifter's best now, is better than their best before: a heavier
     * weight, the same weight for more reps, or the same set lifted earlier.
     *
     * @param other the lifter's earlier best, or {@code null}
     * @return {@code true} if this one is better, or there was none before
     */
    public boolean improvesOn(SliceBest other) {
        if (other == null) {
            return true;
        }
        int byScore = scoreKg.compareTo(other.scoreKg);
        if (byScore != 0) {
            return byScore > 0;
        }
        if (reps != other.reps) {
            return reps > other.reps;
        }
        return achievedAt.isBefore(other.achievedAt);
    }
}
