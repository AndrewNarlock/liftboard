package com.liftboard.gyms.api;

import com.liftboard.gyms.domain.GymSource;
import com.liftboard.gyms.domain.GymStatus;
import com.liftboard.gyms.service.GymViews.GymDetails;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;

/**
 * One gym. Records and leaderboards are added in Phase 3.
 *
 * @param id the gym
 * @param name its name
 * @param address its address, if known
 * @param latitude where it is
 * @param longitude where it is
 * @param status whether it is open
 * @param source where the record came from; OpenStreetMap data needs attribution in the app
 */
@Schema(name = "Gym")
public record GymResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID id,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String name,
        String address,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double latitude,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) double longitude,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) GymStatus status,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) GymSource source) {

    static GymResponse from(GymDetails g) {
        return new GymResponse(g.id(), g.name(), g.address(), g.position().latitude(), g.position().longitude(),
                g.status(), g.source());
    }
}
