package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A lifter's best of one lift on one board, across every gym.
 *
 * @param liftType the lift
 * @param tier the board
 * @param e1rmKg that lift's estimated one-rep max, for interest only
 * @param weightKg the best: the heaviest weight lifted (equal weights: the most reps)
 * @param reps its reps
 * @param gymId where it was lifted
 * @param performedAt when
 * @param liftCount how many lifts of this type the lifter has logged, on either board
 */
public record LiftBest(LiftType liftType, VerificationStatus tier, BigDecimal e1rmKg, BigDecimal weightKg, int reps,
        UUID gymId, Instant performedAt, long liftCount) {
}
