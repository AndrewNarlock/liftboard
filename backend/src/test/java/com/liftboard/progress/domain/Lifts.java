package com.liftboard.progress.domain;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Builds lifts for progress tests. */
final class Lifts {

    static final UUID GYM = UUID.fromString("00000000-0000-7000-8000-000000000001");

    private Lifts() {
    }

    static LiftRecord lift(LiftType type, String weightKg, int reps, String performedAt) {
        return lift(GYM, type, weightKg, reps, performedAt, VerificationStatus.UNVERIFIED);
    }

    static LiftRecord lift(UUID gym, LiftType type, String weightKg, int reps, String performedAt,
            VerificationStatus tier) {
        Instant at = Instant.parse(performedAt);
        return new LiftRecord(UUID.randomUUID(), gym, type, tier, new BigDecimal(weightKg), reps, at, at);
    }
}
