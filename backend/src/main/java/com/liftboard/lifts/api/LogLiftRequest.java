package com.liftboard.lifts.api;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.service.LiftViews.LogLiftCommand;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/**
 * A lift to log. Weights are always in kilograms; the app converts from pounds. There is no field
 * for the verification status: every lift starts unverified, and an unknown field is rejected.
 *
 * @param gymId where it was lifted
 * @param liftType which lift
 * @param weightKg the weight; at most 2 decimals, up to the lift's ceiling
 * @param reps 1 to 10
 * @param note an optional note, up to 280 characters
 * @param bodyWeightKg your body weight now; recorded first if given. Required when your latest
 *     body weight is 30 days old or more
 * @param latitude your phone's position, for a check that you are at the gym; never stored
 * @param longitude see {@code latitude}
 */
@Schema(name = "LogLiftRequest")
public record LogLiftRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull UUID gymId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull LiftType liftType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "140")
        @NotNull @Digits(integer = 3, fraction = 2) BigDecimal weightKg,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "5") @NotNull @Min(1) @Max(10) Integer reps,
        @Size(max = 280) String note,
        @Schema(example = "82.5") @Digits(integer = 3, fraction = 2) BigDecimal bodyWeightKg,
        @DecimalMin("-90") @DecimalMax("90") Double latitude,
        @DecimalMin("-180") @DecimalMax("180") Double longitude) {

    LogLiftCommand toCommand() {
        return new LogLiftCommand(gymId, liftType, weightKg, reps, note, bodyWeightKg, latitude, longitude);
    }
}
