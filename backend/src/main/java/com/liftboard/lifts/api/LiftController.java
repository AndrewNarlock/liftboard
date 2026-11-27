package com.liftboard.lifts.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.lifts.service.LiftService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Logging, deleting and listing lifts. The lifter is always the signed-in caller.
 */
@RestController
@RequestMapping(value = "/api/v1", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Lifts", description = "Log lifts at a gym and see lift history")
@SecurityRequirement(name = "bearer")
@Validated
public class LiftController {

    private final LiftService lifts;

    /**
     * Creates the controller.
     *
     * @param lifts logs and lists lifts
     */
    public LiftController(LiftService lifts) {
        this.lifts = lifts;
    }

    /**
     * Logs a lift for the caller.
     *
     * @param caller the signed-in user
     * @param request the lift
     * @return the saved lift
     */
    @PostMapping(value = "/lifts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "logLift", summary = "Log a lift",
            description = "The lift goes on the gym's Unverified board straight away. Needs a body weight less than "
                    + "30 days old (send `bodyWeightKg` to record one). At most 20 lifts in 24 hours.")
    @ApiResponse(responseCode = "201", description = "The saved lift.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted, the gym is closed, or the body weight "
            + "is missing or too old.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such gym.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "20 lifts in the last 24 hours already.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public LiftResponse log(AuthenticatedUser caller, @Valid @RequestBody LogLiftRequest request) {
        return LiftResponse.from(lifts.log(caller.id(), request.toCommand()));
    }

    /**
     * Deletes one of the caller's lifts.
     *
     * @param caller the signed-in user
     * @param id the lift
     */
    @DeleteMapping("/lifts/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteLift", summary = "Delete one of my lifts",
            description = "Boards and records update straight away.")
    @ApiResponse(responseCode = "204", description = "The lift was deleted.")
    @ApiResponse(responseCode = "404", description = "No such lift among yours.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void delete(AuthenticatedUser caller, @PathVariable UUID id) {
        lifts.delete(caller.id(), id);
    }

    /**
     * Lists a user's lifts, newest first.
     *
     * @param caller the signed-in user
     * @param username whose lifts
     * @param cursor where the previous page ended
     * @param limit how many to return
     * @return one page
     */
    @GetMapping("/users/{username}/lifts")
    @Operation(operationId = "getUserLifts", summary = "A user's lift history",
            description = "Newest first. Private (followers-only) profiles show their lifts only to their owner.")
    @ApiResponse(responseCode = "200", description = "One page of lifts.")
    @ApiResponse(responseCode = "400", description = "The cursor or limit is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "The profile is private.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such user.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public LiftPageResponse history(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$") String username,
            @Parameter(description = "From the previous page's `nextCursor`") @RequestParam(required = false) String cursor,
            @Parameter(description = "1 to 50") @RequestParam(defaultValue = "20") int limit) {
        return LiftPageResponse.from(lifts.history(caller.id(), username, cursor, limit));
    }
}
