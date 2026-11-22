package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.integration.TestBeans.FakeIdentityProviders;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Sign in with Apple and Google. ID tokens are signed with a test key; everything after the
 * signature check (issuer, audience, nonce, account rules) is the production code.
 */
class SocialSignInIT extends IntegrationTest {

    private static final String APPLE = "https://appleid.apple.com";
    private static final String GOOGLE = "https://accounts.google.com";

    @Autowired
    private FakeIdentityProviders providers;

    @Test
    void aNewGoogleUserIsAskedForAProfileThenSignedUp() throws Exception {
        String email = newEmail();
        String token = googleToken(UUID.randomUUID().toString(), email, true);

        HttpResponse<String> first = call("POST", "/api/v1/auth/social",
                Map.of("provider", "GOOGLE", "idToken", token), null);
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(body(first).get("outcome").asString()).isEqualTo("PROFILE_REQUIRED");
        assertThat(body(first).get("email").asString()).isEqualTo(email);

        String username = newUsername();
        HttpResponse<String> second = call("POST", "/api/v1/auth/social",
                Map.of("provider", "GOOGLE", "idToken", token, "profile", profile(username)), null);
        assertThat(second.statusCode()).isEqualTo(200);
        JsonNode result = body(second);
        assertThat(result.get("outcome").asString()).isEqualTo("SIGNED_IN");
        String accessToken = result.get("session").get("accessToken").asString();
        JsonNode me = body(call("GET", "/api/v1/users/me", null, accessToken));
        assertThat(me.get("username").asString()).isEqualTo(username);
        assertThat(me.get("email").asString()).isEqualTo(email);
    }

    @Test
    void aReturningAppleUserIsSignedInStraightAway() throws Exception {
        String subject = "001234." + UUID.randomUUID();
        String email = newEmail();
        String nonce = UUID.randomUUID().toString();
        call("POST", "/api/v1/auth/social", Map.of("provider", "APPLE", "idToken", appleToken(subject, email, nonce),
                "nonce", nonce, "profile", profile(newUsername())), null);

        String laterNonce = UUID.randomUUID().toString();
        // Apple leaves the email out after the first sign-in.
        HttpResponse<String> again = call("POST", "/api/v1/auth/social",
                Map.of("provider", "APPLE", "idToken", appleToken(subject, null, laterNonce), "nonce", laterNonce), null);

        assertThat(again.statusCode()).isEqualTo(200);
        assertThat(body(again).get("outcome").asString()).isEqualTo("SIGNED_IN");
    }

    @Test
    void appleRequiresTheMatchingNonce() throws Exception {
        String nonce = UUID.randomUUID().toString();
        String token = appleToken("apple-" + UUID.randomUUID(), newEmail(), nonce);

        HttpResponse<String> missing = call("POST", "/api/v1/auth/social",
                Map.of("provider", "APPLE", "idToken", token), null);
        HttpResponse<String> wrong = call("POST", "/api/v1/auth/social",
                Map.of("provider", "APPLE", "idToken", token, "nonce", "a different nonce"), null);

        assertThat(missing.statusCode()).isEqualTo(401);
        assertThat(wrong.statusCode()).isEqualTo(401);
    }

    @Test
    void tokensForAnotherAppOrFromAnotherIssuerAreRefused() throws Exception {
        String otherAudience = providers.token(GOOGLE, "someone-elses-app.apps.googleusercontent.com",
                "g-" + UUID.randomUUID(), Map.of("email", newEmail(), "email_verified", true), Duration.ofMinutes(5));
        String otherIssuer = providers.token("https://evil.example", FakeIdentityProviders.GOOGLE_AUDIENCE,
                "g-" + UUID.randomUUID(), Map.of("email", newEmail(), "email_verified", true), Duration.ofMinutes(5));
        String expired = providers.token(GOOGLE, FakeIdentityProviders.GOOGLE_AUDIENCE,
                "g-" + UUID.randomUUID(), Map.of("email", newEmail(), "email_verified", true), Duration.ofMinutes(-5));

        for (String token : new String[] {otherAudience, otherIssuer, expired, "not.a.jwt"}) {
            HttpResponse<String> response = call("POST", "/api/v1/auth/social",
                    Map.of("provider", "GOOGLE", "idToken", token), null);
            assertThat(response.statusCode()).isEqualTo(401);
            assertThat(body(response).get("code").asString()).isEqualTo("UNAUTHENTICATED");
        }
    }

    @Test
    void anUnverifiedGoogleEmailIsRefused() throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/auth/social",
                Map.of("provider", "GOOGLE", "idToken", googleToken("g-" + UUID.randomUUID(), newEmail(), false)), null);

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void aSocialLoginIsNeverAttachedToAnExistingPasswordAccount() throws Exception {
        TestAccount existing = signUp();

        HttpResponse<String> response = call("POST", "/api/v1/auth/social", Map.of("provider", "GOOGLE",
                "idToken", googleToken("g-" + UUID.randomUUID(), existing.email(), true),
                "profile", profile(newUsername())), null);

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(body(response).get("code").asString()).isEqualTo("CONFLICT");
    }

    @Test
    void aSocialSignupStillChecksTheProfile() throws Exception {
        Map<String, Object> underage = new HashMap<>(profile(newUsername()));
        underage.put("birthDate", LocalDate.now().minusYears(16).toString());

        HttpResponse<String> response = call("POST", "/api/v1/auth/social", Map.of("provider", "GOOGLE",
                "idToken", googleToken("g-" + UUID.randomUUID(), newEmail(), true), "profile", underage), null);

        assertThat(response.statusCode()).isEqualTo(400);
        assertThat(body(response).get("errors").get(0).get("field").asString()).isEqualTo("birthDate");
    }

    private String googleToken(String subject, String email, boolean verified) {
        return providers.token(GOOGLE, FakeIdentityProviders.GOOGLE_AUDIENCE, subject,
                Map.of("email", email, "email_verified", verified), Duration.ofMinutes(5));
    }

    private String appleToken(String subject, String email, String rawNonce) {
        Map<String, Object> claims = new HashMap<>();
        claims.put("nonce", HexFormat.of().formatHex(com.liftboard.common.crypto.Hashing.sha256(rawNonce)));
        if (email != null) {
            claims.put("email", email);
            claims.put("email_verified", "true");
        }
        return providers.token(APPLE, FakeIdentityProviders.APPLE_AUDIENCE, subject, claims, Duration.ofMinutes(5));
    }

    private static Map<String, Object> profile(String username) {
        return Map.of("username", username, "birthDate", LocalDate.now().minusYears(25).toString(),
                "division", "WOMEN", "confirmAdult", true);
    }
}
