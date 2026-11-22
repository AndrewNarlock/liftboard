package com.liftboard.auth.api;

import com.liftboard.auth.service.AuthSession;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;

/**
 * A signed-in session. Keep both tokens in the device's secure storage (Keychain or Keystore).
 *
 * @param userId the account
 * @param tokenType always {@code Bearer}
 * @param accessToken send as {@code Authorization: Bearer <accessToken>}; lasts 15 minutes
 * @param accessTokenExpiresAt when to refresh
 * @param refreshToken exchange at {@code POST /api/v1/auth/refresh} for a new pair; single use
 * @param refreshTokenExpiresAt when the session ends if not refreshed
 */
@Schema(name = "Session")
public record SessionResponse(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID userId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED, example = "Bearer") String tokenType,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String accessToken,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant accessTokenExpiresAt,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String refreshToken,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant refreshTokenExpiresAt) {

    static SessionResponse from(AuthSession session) {
        return new SessionResponse(session.userId(), "Bearer", session.accessToken(), session.accessTokenExpiresAt(),
                session.refreshToken(), session.refreshTokenExpiresAt());
    }

    /** Never prints the tokens. */
    @Override
    public String toString() {
        return "SessionResponse[userId=" + userId + "]";
    }
}
