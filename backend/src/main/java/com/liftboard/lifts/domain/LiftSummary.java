package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A lift as lists show it. Holds none of the lifter's private snapshot values.
 *
 * @param id the lift
 * @param gymId where it was lifted
 * @param liftType which lift
 * @param weightKg the weight
 * @param reps the reps
 * @param e1rmKg the estimated one-rep max
 * @param tier which board it is on
 * @param performedAt when it was lifted
 * @param note the lifter's note, or {@code null}
 */
public record LiftSummary(UUID id, UUID gymId, LiftType liftType, BigDecimal weightKg, int reps, BigDecimal e1rmKg,
        VerificationStatus tier, Instant performedAt, String note) {
}
