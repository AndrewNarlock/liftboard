package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A lift as a moderator sees it (docs/adr/0015). No body weight or age: a moderator judges the
 * lift, not the lifter's private details.
 *
 * @param id the lift
 * @param userId the lifter
 * @param username the lifter's username
 * @param gymId the gym
 * @param gymName the gym's name
 * @param liftType the lift
 * @param weightKg the weight
 * @param reps the reps
 * @param e1rmKg the estimated one-rep max
 * @param tier the board it is on
 * @param farFromGym whether it was logged more than 300 m from the gym, or {@code null} if unknown
 * @param note the lifter's note, or {@code null}
 * @param performedAt when it was lifted
 * @param createdAt when it was logged
 * @param reviewedAt when a moderator checked it, or {@code null}
 */
public record ModeratedLift(UUID id, UUID userId, String username, UUID gymId, String gymName,
        LiftType liftType, BigDecimal weightKg, int reps, BigDecimal e1rmKg, VerificationStatus tier,
        Boolean farFromGym, String note, Instant performedAt, Instant createdAt, Instant reviewedAt) {
}
