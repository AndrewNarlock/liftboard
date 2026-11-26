package com.liftboard.gyms.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.gyms.service.GymMapService;
import com.liftboard.gyms.service.GymSubmissionService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Gyms: the map, search, nearby gyms, one gym, and what users send about gyms.
 *
 * <p>The caller's own location is used only to answer the request it came with; it is never
 * stored or logged.
 */
@RestController
@RequestMapping(value = "/api/v1/gyms", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Gyms", description = "The gym map, search, and suggestions and reports for moderators")
@SecurityRequirement(name = "bearer")
@Validated
public class GymController {

    private final GymMapService map;
    private final GymSubmissionService submissions;

    /**
     * Creates the controller.
     *
     * @param map finds gyms
     * @param submissions takes suggestions and reports
     */
    public GymController(GymMapService map, GymSubmissionService submissions) {
        this.map = map;
        this.submissions = submissions;
    }

    /**
     * Returns the gyms in the visible map area.
     *
     * @param bbox the visible rectangle as {@code west,south,east,north}
     * @return up to 200 gyms
     */
    @GetMapping
    @Operation(operationId = "getGymsInArea", summary = "Gyms in a map area",
            description = "Returns at most 200 gyms; `truncated` says there were more. The area may be rounded "
                    + "outward a little, so gyms just off screen can be included.")
    @ApiResponse(responseCode = "200", description = "The gyms.")
    @ApiResponse(responseCode = "400", description = "The box is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymMapResponse inArea(
            @Parameter(description = "west,south,east,north in degrees; west > east crosses longitude 180",
                    example = "-122.6,47.2,-122.5,47.3")
            @RequestParam String bbox) {
        return GymMapResponse.from(map.inArea(bbox));
    }

    /**
     * Searches gyms by name or address.
     *
     * @param q what the user typed
     * @param latitude the caller's position, to rank nearer gyms first
     * @param longitude see {@code latitude}
     * @return the best matches
     */
    @GetMapping("/search")
    @Operation(operationId = "searchGyms", summary = "Search gyms by name or address",
            description = "Small typos still match. Give latitude and longitude together to rank nearer gyms "
                    + "first and get distances.")
    @ApiResponse(responseCode = "200", description = "Up to 20 matches.")
    @ApiResponse(responseCode = "400", description = "The search is too short or too long.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymListResponse search(
            @Parameter(description = "2 to 100 characters") @RequestParam String q,
            @RequestParam(required = false) Double latitude,
            @RequestParam(required = false) Double longitude) {
        return GymListResponse.from(map.search(q, latitude, longitude));
    }

    /**
     * Returns gyms near a point, nearest first.
     *
     * @param latitude the point
     * @param longitude the point
     * @param radiusKm how far to look
     * @return the gyms with their distances
     */
    @GetMapping("/nearby")
    @Operation(operationId = "getNearbyGyms", summary = "Gyms near a point, nearest first")
    @ApiResponse(responseCode = "200", description = "Up to 50 gyms with distances.")
    @ApiResponse(responseCode = "400", description = "The point or radius is not valid.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymListResponse nearby(
            @RequestParam double latitude,
            @RequestParam double longitude,
            @Parameter(description = "1 to 50 km") @RequestParam(defaultValue = "10") double radiusKm) {
        return GymListResponse.from(map.near(latitude, longitude, radiusKm));
    }

    /**
     * Returns one gym.
     *
     * @param id the gym
     * @return the gym
     */
    @GetMapping("/{id}")
    @Operation(operationId = "getGym", summary = "Get a gym")
    @ApiResponse(responseCode = "200", description = "The gym, open or closed.")
    @ApiResponse(responseCode = "404", description = "No such gym.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymResponse get(@PathVariable UUID id) {
        return GymResponse.from(map.get(id));
    }

    /**
     * Suggests a gym that is missing from the map.
     *
     * @param caller the signed-in user
     * @param request the gym
     * @return the submission, waiting for a moderator
     */
    @PostMapping(value = "/suggestions", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "suggestGym", summary = "Suggest a missing gym",
            description = "A moderator reviews it before it appears on the map.")
    @ApiResponse(responseCode = "201", description = "The suggestion was received.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many submissions today.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public GymSubmissionResponse suggest(AuthenticatedUser caller, @Valid @RequestBody SuggestGymRequest request) {
        return GymSubmissionResponse.from(submissions.suggest(caller.id(), request.name(), request.address(),
                request.latitude(), request.longitude(), request.note()));
    }

    /**
     * Reports a problem with a gym.
     *
     * @param caller the signed-in user
     * @param id the gym
     * @param request what is wrong
     */
    @PostMapping(value = "/{id}/reports", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "reportGym", summary = "Report a problem with a gym",
            description = "A moderator reviews it. Sending the same report again changes nothing.")
    @ApiResponse(responseCode = "202", description = "The report was received.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such gym.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many submissions today.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void report(AuthenticatedUser caller, @PathVariable UUID id, @Valid @RequestBody ReportGymRequest request) {
        submissions.report(caller.id(), id, request.reason(), request.note());
    }
}
