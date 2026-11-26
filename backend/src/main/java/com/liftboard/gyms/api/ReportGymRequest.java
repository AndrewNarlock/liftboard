package com.liftboard.gyms.api;

import com.liftboard.gyms.domain.ReportReason;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * A problem with a gym on the map.
 *
 * @param reason what is wrong
 * @param note details for the moderator
 */
@Schema(name = "ReportGymRequest")
public record ReportGymRequest(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) @NotNull ReportReason reason,
        @Size(max = 500) String note) {
}
