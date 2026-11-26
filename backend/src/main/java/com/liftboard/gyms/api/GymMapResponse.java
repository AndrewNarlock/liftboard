package com.liftboard.gyms.api;

import com.liftboard.gyms.service.GymViews.GymArea;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * The gyms in a map area.
 *
 * @param gyms the gyms, at most 200
 * @param truncated {@code true} if the area holds more gyms than were returned; the app asks the
 *     user to zoom in
 */
@Schema(name = "GymMap")
public record GymMapResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<GymSummaryResponse> gyms,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean truncated) {

    static GymMapResponse from(GymArea area) {
        return new GymMapResponse(area.gyms().stream().map(GymSummaryResponse::from).toList(), area.truncated());
    }
}
