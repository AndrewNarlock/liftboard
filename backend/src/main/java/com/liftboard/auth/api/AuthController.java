package com.liftboard.auth.api;

import com.liftboard.auth.service.LoginService;
import com.liftboard.auth.service.PasswordResetService;
import com.liftboard.auth.service.SessionService;
import com.liftboard.auth.service.SignupService;
import com.liftboard.auth.service.SocialSignInService;
import com.liftboard.common.error.ApiError;
import com.liftboard.common.web.AuthenticatedUser;
import com.liftboard.common.web.ClientInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Sign-up, sign-in and sessions (docs/PLAN.md sections 5.1 and 7, docs/adr/0006).
 *
 * <p>Every endpoint here except logout-everywhere is public and rate limited. None of them reveal
 * whether an email address has an account.
 */
@RestController
@RequestMapping(value = "/api/v1/auth", produces = MediaType.APPLICATION_JSON_VALUE)
@Tag(name = "Auth", description = "Sign-up, sign-in and sessions")
@Validated
@ApiResponse(responseCode = "429", description = "Too many attempts; see the Retry-After header.",
        content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
public class AuthController {

    private final SignupService signups;
    private final LoginService logins;
    private final SocialSignInService social;
    private final SessionService sessions;
    private final PasswordResetService passwordResets;

    /**
     * Creates the controller.
     *
     * @param signups email signup
     * @param logins password login
     * @param social Apple and Google sign-in
     * @param sessions refresh and logout
     * @param passwordResets forgotten passwords
     */
    public AuthController(SignupService signups, LoginService logins, SocialSignInService social,
            SessionService sessions, PasswordResetService passwordResets) {
        this.signups = signups;
        this.logins = logins;
        this.social = social;
        this.sessions = sessions;
        this.passwordResets = passwordResets;
    }

    /**
     * Starts a signup and emails a code.
     *
     * @param request the signup form
     * @param client the caller's device
     */
    @PostMapping(value = "/signup", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "startSignup", summary = "Start signing up",
            description = "Emails a 6-digit code. The answer is the same whether or not the email has an account.")
    @ApiResponse(responseCode = "202", description = "Check your email for a code.")
    @ApiResponse(responseCode = "400", description = "A field was not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void signup(@Valid @RequestBody SignupRequest request, ClientInfo client) {
        signups.start(request.email(), request.password(), request.username(), request.birthDate(),
                request.division(), client);
    }

    /**
     * Finishes a signup with the emailed code and signs in.
     *
     * @param request the email and code
     * @param client the caller's device
     * @return the new session
     */
    @PostMapping(value = "/signup/verify", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(operationId = "verifySignup", summary = "Finish signing up with the emailed code")
    @ApiResponse(responseCode = "201", description = "The account was created and you are signed in.")
    @ApiResponse(responseCode = "400", description = "The code is wrong, expired or used up (INVALID_CODE).",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "The username or email was taken meanwhile.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public SessionResponse verifySignup(@Valid @RequestBody VerifySignupRequest request, ClientInfo client) {
        return SessionResponse.from(signups.verify(request.email(), request.code(), request.deviceName(), client));
    }

    /**
     * Emails a new signup code.
     *
     * @param request the email used to sign up
     * @param client the caller's device
     */
    @PostMapping(value = "/signup/resend", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "resendSignupCode", summary = "Send a new signup code")
    @ApiResponse(responseCode = "202", description = "If a signup is waiting, a new code was sent.")
    public void resend(@Valid @RequestBody EmailRequest request, ClientInfo client) {
        signups.resend(request.email(), client);
    }

    /**
     * Checks whether a username can be registered.
     *
     * @param username the username to check
     * @param client the caller's device
     * @return whether it is available
     */
    @GetMapping("/username-availability")
    @Operation(operationId = "checkUsername", summary = "Check whether a username is free")
    public UsernameAvailabilityResponse usernameAvailability(
            @RequestParam @NotBlank @Size(max = 50) String username, ClientInfo client) {
        Optional<String> problem = signups.usernameProblem(username, client);
        return new UsernameAvailabilityResponse(username, problem.isEmpty(), problem.orElse(null));
    }

    /**
     * Signs in with email and password.
     *
     * @param request the email and password
     * @param client the caller's device
     * @return the new session
     */
    @PostMapping(value = "/login", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "login", summary = "Sign in with email and password")
    @ApiResponse(responseCode = "200", description = "Signed in.")
    @ApiResponse(responseCode = "401", description = "The email or password is incorrect (INVALID_CREDENTIALS).",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public SessionResponse login(@Valid @RequestBody LoginRequest request, ClientInfo client) {
        return SessionResponse.from(logins.login(request.email(), request.password(), request.deviceName(), client));
    }

    /**
     * Signs in or signs up with Apple or Google.
     *
     * @param request the provider's ID token, and a profile for new users
     * @param client the caller's device
     * @return a session, or a request for profile details
     */
    @PostMapping(value = "/social", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "socialSignIn", summary = "Sign in with Apple or Google",
            description = "New users get outcome PROFILE_REQUIRED; call again with the same token and a profile.")
    @ApiResponse(responseCode = "200", description = "Signed in, or a profile is required.")
    @ApiResponse(responseCode = "401", description = "The ID token could not be verified.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "409", description = "A password account already uses this email.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public SocialSignInResponse socialSignIn(@Valid @RequestBody SocialSignInRequest request, ClientInfo client) {
        SocialSignInService.NewProfile profile = request.profile() == null ? null
                : new SocialSignInService.NewProfile(request.profile().username(), request.profile().birthDate(),
                        request.profile().division());
        return SocialSignInResponse.from(social.signIn(request.provider().toAuthProvider(), request.idToken(),
                request.nonce(), profile, request.deviceName(), client));
    }

    /**
     * Exchanges a refresh token for a new pair of tokens.
     *
     * @param request the refresh token
     * @param client the caller's device
     * @return the new session
     */
    @PostMapping(value = "/refresh", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Operation(operationId = "refreshSession", summary = "Refresh the session",
            description = "Each refresh token works once. Using one twice signs out that session everywhere.")
    @ApiResponse(responseCode = "200", description = "New tokens.")
    @ApiResponse(responseCode = "401", description = "The session has ended; sign in again.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public SessionResponse refresh(@Valid @RequestBody RefreshRequest request, ClientInfo client) {
        return SessionResponse.from(sessions.refresh(request.refreshToken(), client));
    }

    /**
     * Signs out the session a refresh token belongs to.
     *
     * @param request the refresh token
     */
    @PostMapping(value = "/logout", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "logout", summary = "Sign out on this device")
    @ApiResponse(responseCode = "204", description = "Signed out.")
    public void logout(@Valid @RequestBody RefreshRequest request) {
        sessions.logout(request.refreshToken());
    }

    /**
     * Signs out every device of the caller.
     *
     * @param caller the signed-in user
     * @param client the caller's device
     */
    @PostMapping("/logout-all")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @SecurityRequirement(name = "bearer")
    @Operation(operationId = "logoutEverywhere", summary = "Sign out on every device")
    @ApiResponse(responseCode = "204", description = "Every session was ended.")
    public void logoutEverywhere(AuthenticatedUser caller, ClientInfo client) {
        sessions.logoutEverywhere(caller.id(), client);
    }

    /**
     * Emails a password reset code.
     *
     * @param request the account's email
     * @param client the caller's device
     */
    @PostMapping(value = "/password-reset", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(operationId = "requestPasswordReset", summary = "Email a password reset code",
            description = "The answer is the same whether or not the email has an account.")
    @ApiResponse(responseCode = "202", description = "If the account exists, a code was sent.")
    public void requestPasswordReset(@Valid @RequestBody EmailRequest request, ClientInfo client) {
        passwordResets.request(request.email(), client);
    }

    /**
     * Sets a new password with the emailed code and signs out every device.
     *
     * @param request the email, code and new password
     * @param client the caller's device
     */
    @PostMapping(value = "/password-reset/confirm", consumes = MediaType.APPLICATION_JSON_VALUE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Operation(operationId = "confirmPasswordReset", summary = "Set a new password with the emailed code")
    @ApiResponse(responseCode = "204", description = "The password was changed. Sign in with it.")
    @ApiResponse(responseCode = "400", description = "The code or new password was not accepted.",
            content = @Content(mediaType = ApiError.MEDIA_TYPE, schema = @Schema(implementation = ApiError.class)))
    public void confirmPasswordReset(@Valid @RequestBody PasswordResetConfirmRequest request, ClientInfo client) {
        passwordResets.confirm(request.email(), request.code(), request.newPassword(), client);
    }
}
