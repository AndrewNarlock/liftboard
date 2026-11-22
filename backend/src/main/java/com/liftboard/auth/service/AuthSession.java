package com.liftboard.auth.service;

import java.time.Instant;
import java.util.UUID;

/**
 * A signed-in session handed to the app: a short access token and a long refresh token.
 *
 * @param userId the account
 * @param accessToken a JWT for the {@code Authorization: Bearer} header
 * @param accessTokenExpiresAt when the access token expires
 * @param refreshToken an opaque token to get the next pair; store it in the device keychain
 * @param refreshTokenExpiresAt when the refresh token expires
 */
public record AuthSession(UUID userId, String accessToken, Instant accessTokenExpiresAt, String refreshToken,
        Instant refreshTokenExpiresAt) {

    /** Never prints the tokens. */
    @Override
    public String toString() {
        return "AuthSession[userId=" + userId + ", tokens=<hidden>]";
    }
}
