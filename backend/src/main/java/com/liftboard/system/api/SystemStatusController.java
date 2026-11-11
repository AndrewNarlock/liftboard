package com.liftboard.system.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.system.service.SystemStatusService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Public endpoint the mobile app calls to learn whether the service is reachable and working. */
@RestController
@RequestMapping("/api/v1")
@Tag(name = "System", description = "Service status")
public class SystemStatusController {

    private final SystemStatusService service;

    /**
     * Creates the controller.
     *
     * @param service performs the status check
     */
    public SystemStatusController(SystemStatusService service) {
        this.service = service;
    }

    /**
     * Reports whether the service is usable. Public: no token is needed.
     *
     * @return the status when the service and its database are working; otherwise the shared error
     *     handling answers with 503
     */
    @GetMapping(value = "/health", produces = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "getHealth", summary = "Check that the service is up",
            description = "Public. Returns 200 when the API can reach its database, 503 otherwise.")
    @ApiResponse(responseCode = "200", description = "The service is up.")
    @ApiResponse(responseCode = "503", description = "The service is temporarily unavailable.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public HealthResponse health() {
        return HealthResponse.from(service.check());
    }
}
