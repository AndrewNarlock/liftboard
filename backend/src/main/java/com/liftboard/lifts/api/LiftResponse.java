package com.liftboard.lifts.api;

import com.liftboard.lifts.domain.LiftSummary;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.lifts.service.LiftViews.GymLift;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * A logged lift. Never includes the lifter's body weight or age at the time.
 *
 * @param id the lift
 * @param gymId where it was lifted
 * @param gymName the gym's name
 * @param liftType which lift
 * @param weightKg the weight
 * @param reps the reps
 * @param e1rmKg the estimated one-rep max, the ranking score
 * @param verificationStatus which board it is on; every lift starts unverified
 * @param performedAt when it was lifted
 * @param note the lifter's note
 */
@Schema(name = "Lift")
public record LiftResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID gymId,
        String gymName,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal e1rmKg,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus verificationStatus,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant performedAt,
        String note) {

    static LiftResponse from(GymLift gymLift) {
        LiftSummary l = gymLift.lift();
        return new LiftResponse(l.id(), l.gymId(), gymLift.gymName(), l.liftType(), l.weightKg(), l.reps(), l.e1rmKg(),
                l.tier(), l.performedAt(), l.note());
    }
}
