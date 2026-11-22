package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * Whether a username can be registered.
 *
 * @param username the username that was checked
 * @param available {@code true} if it is valid and free
 * @param reason why not, when it is not available
 */
@Schema(name = "UsernameAvailability")
public record UsernameAvailabilityResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean available,
        String reason) {
}
