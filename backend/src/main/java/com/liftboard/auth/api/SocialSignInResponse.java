package com.liftboard.auth.api;

import com.liftboard.auth.service.SocialSignInService;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The result of a social sign-in.
 *
 * @param outcome {@code SIGNED_IN}: {@code session} is set. {@code PROFILE_REQUIRED}: the person is
 *     new; ask for a username, birth date and division, then call again with the same token and a
 *     {@code profile}
 * @param session the session, when signed in
 * @param email the provider's email address, when a profile is required (to show in the form)
 */
@Schema(name = "SocialSignInResult")
public record SocialSignInResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) SocialSignInService.Outcome outcome,
        SessionResponse session,
        String email) {

    static SocialSignInResponse from(SocialSignInService.Result result) {
        return new SocialSignInResponse(result.outcome(),
                result.session() == null ? null : SessionResponse.from(result.session()), result.email());
    }
}
