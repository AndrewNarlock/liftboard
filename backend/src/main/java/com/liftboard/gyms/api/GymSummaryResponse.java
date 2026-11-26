package com.liftboard.gyms.api;

import com.liftboard.gyms.domain.GymSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * A gym on the map or in a list.
 *
 * @param id the gym
 * @param name its name
 * @param address its address, if known
 * @param latitude where it is
 * @param longitude where it is
 * @param distanceMeters how far it is from the point searched around; absent on the map
 */
@Schema(name = "GymSummary")
public record GymSummaryResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        String address,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double latitude,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double longitude,
        Double distanceMeters) {

    static GymSummaryResponse from(GymSummary g) {
        return new GymSummaryResponse(g.id(), g.name(), g.address(), g.position().latitude(),
                g.position().longitude(), g.distanceMeters());
    }
}
