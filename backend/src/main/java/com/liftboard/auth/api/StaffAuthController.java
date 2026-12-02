package com.liftboard.auth.api;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.auth.service.StaffDirectory;
import com.liftboard.auth.service.StaffSignInService;
import com.liftboard.auth.service.StaffSignInService.StaffSession;
import com.liftboard.common.error.ApiError;
import com.liftboard.common.error.ApiException;
import com.liftboard.common.error.ErrorCode;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Staff sign-in for the admin page (docs/PLAN.md section 7, docs/adr/0016): email, password and a
 * TOTP code. The answer is a 30-minute staff token that only {@code /api/v1/admin/**} accepts.
 */
@RestController
@RequestMapping(value = "/api/v1/admin", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Admin", description = "The moderators' admin page. Staff tokens only.")
@Validated
public class StaffAuthController {

    private final StaffSignInService signIns;
    private final StaffDirectory directory;

    /**
     * Creates the controller.
     *
     * @param signIns staff sign-in
     * @param directory staff roles
     */
    public StaffAuthController(StaffSignInService signIns, StaffDirectory directory) {
        this.signIns = signIns;
        this.directory = directory;
    }

    /**
     * Signs a staff member in.
     *
     * @param request email, password and code
     * @param client the caller's device
     * @return the staff session
     */
    @PostMapping(value = "/auth/sign-in", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "staffSignIn", summary = "Sign in to the admin page",
            description = "Needs the account's password and the current code from its authenticator app. Every "
                    + "failure gets the same answer.")
    @ApiResponse(responseCode = "200", description = "Signed in.")
    @ApiResponse(responseCode = "401", description = "The email, password or code is incorrect.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "429", description = "Too many attempts; see the Retry-After header.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public StaffSessionResponse signIn(@Valid @RequestBody StaffSignInRequest request, ClientInfo client) {
        return StaffSessionResponse.from(signIns.signIn(request.email(), request.password(), request.code(), client));
    }

    /**
     * Says who is signed in to the admin page.
     *
     * @param user the caller, from a staff token
     * @return the caller's role
     */
    @GetMapping("/me")
    @Operation(operationId = "staffMe", summary = "Who is signed in to the admin page")
    public StaffMeResponse me(AuthenticatedUser user) {
        StaffRole role = directory.roleOf(user.id())
                .orElseThrow(() -> new ApiException(ErrorCode.FORBIDDEN, "Not staff."));
        return new StaffMeResponse(role);
    }

    /**
     * Staff sign-in details.
     *
     * @param email the account's email
     * @param password the account's password
     * @param code the six-digit code from the authenticator app
     */
    @Schema(name = "StaffSignInRequest")
    public record StaffSignInRequest(
            @NotBlank @Email @Size(max = 254) String email,
            @NotNull @Size(max = 512) String password,
            @NotBlank @Pattern(regexp = "^[0-9 ]{6,8}$") String code) {

        /** Never prints the password or code. */
        @Override
        public String toString() {
            return "StaffSignInRequest[]";
        }
    }

    /**
     * A staff session.
     *
     * @param accessToken send as {@code Authorization: Bearer}; admin endpoints only
     * @param expiresAt when it stops working; sign in again after that
     * @param username the staff member
     * @param role what they may do
     */
    @Schema(name = "StaffSessionResponse")
    public record StaffSessionResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String accessToken,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) StaffRole role) {

        static StaffSessionResponse from(StaffSession session) {
            return new StaffSessionResponse(session.accessToken(), session.expiresAt(), session.username(),
                    session.role());
        }

        /** Never prints the token. */
        @Override
        public String toString() {
            return "StaffSessionResponse[username=" + username + "]";
        }
    }

    /**
     * The signed-in staff member.
     *
     * @param role what they may do
     */
    @Schema(name = "StaffMeResponse")
    public record StaffMeResponse(@Schema(requiredMode = Schema.RequiredMode.REQUIRED) StaffRole role) {
    }
}
