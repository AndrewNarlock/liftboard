package com.liftboard.lifts.api;

import com.liftboard.lifts.service.LiftViews.LiftPage;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/**
 * A page of lift history.
 *
 * @param lifts newest first
 * @param nextCursor pass as {@code cursor} to get the next page; absent on the last page
 */
@Schema(name = "LiftPage")
public record LiftPageResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LiftResponse> lifts,
        String nextCursor) {

    static LiftPageResponse from(LiftPage page) {
        return new LiftPageResponse(page.lifts().stream().map(LiftResponse::from).toList(), page.nextCursor());
    }
}
