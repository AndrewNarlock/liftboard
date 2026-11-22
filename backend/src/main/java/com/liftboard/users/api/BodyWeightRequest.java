package com.liftboard.users.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A body-weight measurement. Weights are always sent in kilograms; the app converts from pounds.
 *
 * @param weightKg 25 to 350, at most 2 decimals
 * @param recordedAt when it was measured; leave out for now
 */
@Schema(name = "BodyWeightRequest")
public record BodyWeightRequest(
        @NotNull @Digits(integer = 3, fraction = 2) @Schema(example = "82.5") BigDecimal weightKg,
        Instant recordedAt) {
}
