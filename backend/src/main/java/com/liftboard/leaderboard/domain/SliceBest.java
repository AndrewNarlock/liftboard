package com.liftboard.leaderboard.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * A lifter's best for one gym, lift and tier, as the all-time board ranks it: higher score first,
 * then the earlier lift, then the lower user id.
 *
 * @param liftId the best lift
 * @param scoreKg its estimated one-rep max
 * @param achievedAt when it was lifted
 */
public record SliceBest(UUID liftId, BigDecimal scoreKg, Instant achievedAt) {

    /** Checks that every value is present. */
    public SliceBest {
        Objects.requireNonNull(liftId, "liftId");
        Objects.requireNonNull(scoreKg, "scoreKg");
        Objects.requireNonNull(achievedAt, "achievedAt");
    }

    /**
     * Returns whether this best, the lifter's best now, is better than their best before: a higher
     * score, or the same score lifted earlier.
     *
     * @param other the lifter's earlier best, or {@code null}
     * @return {@code true} if this one is better, or there was none before
     */
    public boolean improvesOn(SliceBest other) {
        if (other == null) {
            return true;
        }
        int byScore = scoreKg.compareTo(other.scoreKg);
        return byScore > 0 || (byScore == 0 && achievedAt.isBefore(other.achievedAt));
    }
}
