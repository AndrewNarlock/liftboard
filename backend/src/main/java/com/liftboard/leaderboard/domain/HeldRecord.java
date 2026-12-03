package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A gym record a lifter holds: first place on that gym's all-time board for one lift and tier.
 *
 * @param gymId the gym
 * @param liftType the lift
 * @param tier the board
 * @param weightKg the record: the weight lifted
 * @param reps the reps
 * @param achievedAt when it was lifted
 */
public record HeldRecord(UUID gymId, LiftType liftType, VerificationStatus tier, BigDecimal weightKg, int reps,
        Instant achievedAt) {
}
