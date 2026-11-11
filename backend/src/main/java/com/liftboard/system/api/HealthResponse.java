package com.liftboard.system.api;

import com.liftboard.system.domain.SystemStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/**
 * The body of a successful health check.
 *
 * @param status always {@code UP}; when the service is not usable the endpoint answers 503 instead
 * @param version the version of the running backend build
 * @param serverTime the server's current time in UTC
 */
@Schema(name = "HealthResponse", description = "Returned when the service is up and can reach its database.")
public record HealthResponse(
        @Schema(allowableValues = "UP", example = "UP", requiredMode = Schema.RequiredMode.REQUIRED)
        String status,
        @Schema(example = "0.1.0", requiredMode = Schema.RequiredMode.REQUIRED)
        String version,
        @Schema(example = "2026-11-11T09:30:00Z", requiredMode = Schema.RequiredMode.REQUIRED)
        Instant serverTime) {

    /** The only value {@link #status()} ever has. */
    public static final String UP = "UP";

    /**
     * Converts the domain status into its API form.
     *
     * @param status the result of a successful check
     * @return the response body
     */
    public static HealthResponse from(SystemStatus status) {
        return new HealthResponse(UP, status.version(), status.checkedAt());
    }
}
