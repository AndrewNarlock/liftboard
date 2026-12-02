package com.liftboard.moderation.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.moderation.domain.ReportReason;
import com.liftboard.moderation.domain.ReportTargetType;
import com.liftboard.moderation.service.ReportService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Reporting posts, comments, profiles and lifts (docs/PLAN.md section 5.6, docs/adr/0015).
 */
@RestController
@RequestMapping(value = "/api/v1/reports", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Safety", description = "Reports")
@Validated
public class ReportController {

    private final ReportService reports;

    /**
     * Creates the controller.
     *
     * @param reports report handling
     */
    public ReportController(ReportService reports) {
        this.reports = reports;
    }

    /**
     * Reports something to the moderators.
     *
     * @param caller the caller
     * @param request what and why
     */
    @PostMapping(consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "createReport", summary = "Report a post, comment, profile or lift",
            description = "A moderator looks at reports within 24 hours. Reporting the same thing again changes "
                    + "nothing. A post or comment reported by three different people is hidden until a moderator "
                    + "looks. The reported person is never told who reported them.")
    @ApiResponse(responseCode = "202", description = "Received.")
    @ApiResponse(responseCode = "400", description = "Missing target, your own content, or a note that is too long.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such thing, or you cannot see it.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many reports today.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void report(AuthenticatedUser caller, @Valid @RequestBody ReportRequest request) {
        reports.report(caller.id(), request.targetType(), request.targetId(), request.username(), request.reason(),
                request.details());
    }

    /**
     * A report.
     *
     * @param targetType what kind of thing
     * @param targetId the post, comment or lift; leave out for a profile
     * @param username the profile's username; only for a profile
     * @param reason why
     * @param details anything the moderator should know, optional
     */
    @Schema(name = "ReportRequest")
    public record ReportRequest(
            @NotNull ReportTargetType targetType,
            UUID targetId,
            @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$") String username,
            @NotNull ReportReason reason,
            @Size(max = 500) String details) {
    }
}
