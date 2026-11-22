package com.liftboard.users.api;

import com.liftboard.users.service.ProfileViews.BodyWeight;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A saved body-weight measurement.
 *
 * @param weightKg kilograms
 * @param recordedAt when it was measured
 */
@Schema(name = "BodyWeight")
public record BodyWeightResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant recordedAt) {

    static BodyWeightResponse from(BodyWeight weight) {
        return new BodyWeightResponse(weight.weightKg(), weight.recordedAt());
    }
}
