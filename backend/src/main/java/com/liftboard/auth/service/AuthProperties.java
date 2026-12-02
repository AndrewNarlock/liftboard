package com.liftboard.auth.service;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * Sign-in settings, read from {@code liftboard.auth.*}. Defaults follow docs/PLAN.md section 7.
 *
 * @param issuer the {@code iss} claim of our access tokens
 * @param audience the {@code aud} claim of our access tokens
 * @param accessTokenTtl access token lifetime (15 minutes)
 * @param refreshTokenTtl refresh token lifetime (30 days)
 * @param codeTtl lifetime of an emailed code (15 minutes)
 * @param codeMaxAttempts wrong attempts before a code stops working
 * @param apple Sign in with Apple
 * @param google Sign in with Google
 * @param staffTokenTtl lifetime of an admin-page token (30 minutes; there is no refresh token, so
 *     a moderator signs in again with password and code after it)
 * @param accessCheckTtl how long the answer to "may this account still use the API" is cached per
 *     account ({@link AccessGate}); a ban in the same process takes effect at once regardless
 */
@ConfigurationProperties("liftboard.auth")
@Validated
public record AuthProperties(
        @NotBlank @DefaultValue("liftboard") String issuer,
        @NotBlank @DefaultValue("liftboard-app") String audience,
        @NotNull @DefaultValue("15m") Duration accessTokenTtl,
        @NotNull @DefaultValue("30d") Duration refreshTokenTtl,
        @NotNull @DefaultValue("15m") Duration codeTtl,
        @Min(1) @Max(10) @DefaultValue("5") int codeMaxAttempts,
        @Valid @NotNull @DefaultValue Provider apple,
        @Valid @NotNull @DefaultValue Provider google,
        @NotNull @DefaultValue("30m") Duration staffTokenTtl,
        @NotNull @DefaultValue("30s") Duration accessCheckTtl) {

    /**
     * One social sign-in provider. It is switched off until at least one audience is configured.
     *
     * @param audiences accepted {@code aud} values of the provider's ID tokens: for Apple the app's
     *     bundle id (and {@code host.exp.Exponent} while testing in Expo Go); for Google the OAuth
     *     client ids (the web client id when using the native Google Sign-In library)
     */
    public record Provider(@NotNull @DefaultValue List<@NotBlank String> audiences) {

        /** Makes the list unmodifiable. */
        public Provider {
            audiences = audiences == null ? List.of() : List.copyOf(audiences);
        }

        /**
         * Returns whether this provider is configured.
         *
         * @return {@code true} if at least one audience is set
         */
        public boolean enabled() {
            return !audiences.isEmpty();
        }
    }
}
