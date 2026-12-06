package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One of a lifter's lifts, as progress needs it: no body weight or age.
 *
 * @param id the lift
 * @param gymId where it was lifted
 * @param liftType which lift
 * @param tier the Verified or Unverified board
 * @param weightKg the weight on the bar
 * @param reps the reps
 * @param performedAt when it was lifted
 * @param createdAt when it was saved
 */
public record LiftRecord(UUID id, UUID gymId, LiftType liftType, VerificationStatus tier, BigDecimal weightKg,
        int reps, Instant performedAt, Instant createdAt) {

    /** Checks that every value is present. */
    public LiftRecord {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(liftType, "liftType");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(weightKg, "weightKg");
        Objects.requireNonNull(performedAt, "performedAt");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** @return {@code true} if the lift's video was approved */
    public boolean verified() {
        return tier == VerificationStatus.VERIFIED;
    }
}
