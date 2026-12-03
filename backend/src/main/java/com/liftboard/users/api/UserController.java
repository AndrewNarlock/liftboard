package com.liftboard.users.api;

import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import com.liftboard.users.service.AccountDeletionService;
import com.liftboard.users.service.DataExportService;
import com.liftboard.users.service.ProfileService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Profiles and account settings. Every {@code /users/me} endpoint acts on the signed-in caller,
 * whose id comes from the access token; there is no endpoint that changes another user.
 */
@RestController
@RequestMapping(value = "/api/v1/users", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Users", description = "Profiles, settings, account deletion and data export")
@SecurityRequirement(name = "bearer")
@Validated
public class UserController {

    private final ProfileService profiles;
    private final AccountDeletionService deletion;
    private final DataExportService export;

    /**
     * Creates the controller.
     *
     * @param profiles reads and edits profiles
     * @param deletion deletes accounts
     * @param export builds data exports
     */
    public UserController(ProfileService profiles, AccountDeletionService deletion, DataExportService export) {
        this.profiles = profiles;
        this.deletion = deletion;
        this.export = export;
    }

    /**
     * Returns the caller's own profile.
     *
     * @param caller the signed-in user
     * @return the profile, including private fields
     */
    @GetMapping("/me")
    @Operation(operationId = "getMyProfile", summary = "Get my profile")
    public MyProfileResponse me(AuthenticatedUser caller) {
        return MyProfileResponse.from(profiles.me(caller.id()));
    }

    /**
     * Changes the caller's profile and settings.
     *
     * @param caller the signed-in user
     * @param request the fields to change
     * @return the updated profile
     */
    @PatchMapping(value = "/me", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "updateMyProfile", summary = "Change my profile or settings",
            description = "Only the fields sent are changed.")
    @ApiResponse(responseCode = "200", description = "The updated profile.")
    @ApiResponse(responseCode = "400", description = "A value was not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public MyProfileResponse update(AuthenticatedUser caller, @Valid @RequestBody UpdateProfileRequest request) {
        return MyProfileResponse.from(profiles.update(caller.id(), request.toChanges()));
    }

    /**
     * Deletes the caller's account. Personal data is wiped at once and the rest is purged within
     * 30 days. Every session is signed out.
     *
     * @param caller the signed-in user
     * @param client the caller's device, for the audit log
     */
    @DeleteMapping("/me")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "deleteMyAccount", summary = "Delete my account",
            description = "Cannot be undone. Signs out every device.")
    @ApiResponse(responseCode = "204", description = "The account was deleted.")
    public void delete(AuthenticatedUser caller, ClientInfo client) {
        deletion.delete(caller.id(), client.ipAddress());
    }

    /**
     * Returns everything stored about the caller.
     *
     * @param caller the signed-in user
     * @return the export document
     */
    @GetMapping("/me/export")
    @Operation(operationId = "exportMyData", summary = "Download my data")
    public DataExportResponse export(AuthenticatedUser caller) {
        return DataExportResponse.from(export.export(caller.id()));
    }

    /**
     * Sets the caller's avatar from a finished upload.
     *
     * @param caller the signed-in user
     * @param request the upload to use
     * @return the updated profile
     */
    @PutMapping(value = "/me/avatar", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "setMyAvatar", summary = "Set my avatar from an upload",
            description = "The image is checked, cropped square, resized and re-encoded without metadata.")
    @ApiResponse(responseCode = "200", description = "The updated profile.")
    @ApiResponse(responseCode = "400", description = "The file is missing or is not an acceptable image.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "403", description = "Profile pictures are switched off for now.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "No such pending upload for this user.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public MyProfileResponse setAvatar(AuthenticatedUser caller, @Valid @RequestBody SetAvatarRequest request) {
        return MyProfileResponse.from(profiles.setAvatar(caller.id(), request.uploadId()));
    }

    /**
     * Removes the caller's avatar.
     *
     * @param caller the signed-in user
     * @return the updated profile
     */
    @DeleteMapping("/me/avatar")
    @Operation(operationId = "removeMyAvatar", summary = "Remove my avatar")
    public MyProfileResponse removeAvatar(AuthenticatedUser caller) {
        return MyProfileResponse.from(profiles.removeAvatar(caller.id()));
    }

    /**
     * Records the caller's body weight.
     *
     * @param caller the signed-in user
     * @param request the measurement
     * @return the saved measurement
     */
    @PostMapping(value = "/me/body-weight", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "recordBodyWeight", summary = "Record my body weight",
            description = "Private: other users only ever see the weight class.")
    @ApiResponse(responseCode = "201", description = "The saved measurement.")
    @ApiResponse(responseCode = "400", description = "A value was out of range.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public BodyWeightResponse recordBodyWeight(AuthenticatedUser caller, @Valid @RequestBody BodyWeightRequest request) {
        return BodyWeightResponse.from(profiles.recordBodyWeight(caller.id(), request.weightKg(), request.recordedAt()));
    }

    /**
     * Returns another user's profile as the caller may see it.
     *
     * @param caller the signed-in user
     * @param username whose profile
     * @return the profile; limited when it is private to the caller
     */
    @GetMapping("/{username}")
    @Operation(operationId = "getProfile", summary = "Get a user's profile",
            description = "Never includes email, birth date, height or weight.")
    @ApiResponse(responseCode = "200", description = "The profile.")
    @ApiResponse(responseCode = "404", description = "No such user.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public PublicProfileResponse profile(AuthenticatedUser caller,
            @PathVariable @Pattern(regexp = "^[A-Za-z0-9_]{3,20}$") String username) {
        return PublicProfileResponse.from(profiles.publicProfile(caller.id(), username));
    }
}
