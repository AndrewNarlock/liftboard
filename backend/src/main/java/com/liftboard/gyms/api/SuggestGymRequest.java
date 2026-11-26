package com.liftboard.gyms.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A gym that is missing from the map.
 *
 * @param name the gym's name
 * @param address its address, if the user knows it
 * @param latitude where it is
 * @param longitude where it is
 * @param note anything else for the moderator
 */
@Schema(name = "SuggestGymRequest")
public record SuggestGymRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank @Size(max = 120) String name,
        @Size(max = 300) String address,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("-90") @DecimalMax("90")
        Double latitude,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull @DecimalMin("-180") @DecimalMax("180")
        Double longitude,
        @Size(max = 500) String note) {
}
