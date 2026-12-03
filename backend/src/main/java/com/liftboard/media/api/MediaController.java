package com.liftboard.media.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.media.service.UploadService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Pre-signed uploads. Files go straight to storage, never through the API. */
@RestController
@RequestMapping("/api/v1/media")
@Tag(name = "Media", description = "Uploads")
@SecurityRequirement(name = "bearer")
public class MediaController {

    private final UploadService uploads;

    /**
     * Creates the controller.
     *
     * @param uploads creates pre-signed uploads
     */
    public MediaController(UploadService uploads) {
        this.uploads = uploads;
    }

    /**
     * Creates a pre-signed upload URL for one file.
     *
     * @param caller the signed-in user
     * @param request what will be uploaded
     * @return where and how to upload it
     */
    @PostMapping(value = "/uploads", consumes = MediaType.APPLICATION_JSON_VALUE,
            produces = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "createUpload", summary = "Get a URL to upload one file",
            description = "The URL accepts exactly the declared type and size and expires in 5 minutes.")
    @ApiResponse(responseCode = "201", description = "Upload the file to the returned URL.")
    @ApiResponse(responseCode = "400", description = "Type or size not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Profile picture uploads are switched off for now.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many uploads.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public UploadTicketResponse createUpload(AuthenticatedUser caller, @Valid @RequestBody CreateUploadRequest request) {
        return UploadTicketResponse.from(
                uploads.createUpload(caller.id(), request.purpose(), request.contentType(), request.sizeBytes()));
    }
}
