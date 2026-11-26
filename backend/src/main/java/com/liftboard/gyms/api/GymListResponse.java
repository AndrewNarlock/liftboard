package com.liftboard.gyms.api;

import com.liftboard.gyms.domain.GymSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * Gyms from a search or a nearby request, best match or nearest first.
 *
 * @param gyms the gyms
 */
@Schema(name = "GymList")
public record GymListResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<GymSummaryResponse> gyms) {

    static GymListResponse from(List<GymSummary> gyms) {
        return new GymListResponse(gyms.stream().map(GymSummaryResponse::from).toList());
    }
}
