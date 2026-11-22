package com.liftboard.auth.api;

import com.liftboard.auth.domain.AuthProvider;
import com.liftboard.users.domain.Division;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

/**
 * Signs in, or signs up, with Apple or Google.
 *
 * @param provider which provider issued the token
 * @param idToken the ID token from the provider's sign-in SDK
 * @param nonce the random value the app generated for this sign-in; its SHA-256 was given to the
 *     provider. Required for Apple
 * @param profile leave out on the first call; send it when the response asks for a profile
 * @param deviceName a short name for this device; optional
 */
@Schema(name = "SocialSignInRequest")
public record SocialSignInRequest(
        @NotNull Provider provider,
        @NotBlank @Size(max = 8192) String idToken,
        @Size(max = 200) String nonce,
        @Valid Profile profile,
        @Size(max = 100) String deviceName) {

    /** Never prints the token. */
    @Override
    public String toString() {
        return "SocialSignInRequest[provider=" + provider + "]";
    }

    /** The providers accepted here. */
    @Schema(name = "SocialProvider")
    public enum Provider {
        /** Sign in with Apple. */
        APPLE(AuthProvider.APPLE),
        /** Sign in with Google. */
        GOOGLE(AuthProvider.GOOGLE);

        private final AuthProvider authProvider;

        Provider(AuthProvider authProvider) {
            this.authProvider = authProvider;
        }

        AuthProvider toAuthProvider() {
            return authProvider;
        }
    }

    /**
     * Details a new user must give before the account is created.
     *
     * @param username 3 to 20 letters, digits or underscores
     * @param birthDate the birth date; you must be 18 or older
     * @param division the leaderboard division
     * @param confirmAdult must be {@code true}
     */
    @Schema(name = "SocialProfile")
    public record Profile(
            @NotBlank @Size(max = 20) String username,
            @NotNull LocalDate birthDate,
            @NotNull Division division,
            @AssertTrue(message = "you must confirm you are 18 or older") boolean confirmAdult) {
    }
}
