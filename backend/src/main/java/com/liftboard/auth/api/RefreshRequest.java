package com.liftboard.auth.api;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Carries a refresh token, to refresh a session or to sign out.
 *
 * @param refreshToken the refresh token the app holds
 */
@Schema(name = "RefreshRequest")
public record RefreshRequest(@NotBlank @Size(max = 200) String refreshToken) {

    /** Never prints the token. */
    @Override
    public String toString() {
        return "RefreshRequest[]";
    }
}
