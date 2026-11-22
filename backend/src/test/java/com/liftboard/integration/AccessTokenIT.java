package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.crypto.SecretKeys;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Only access tokens we signed, for us, that have not expired, open protected endpoints. Each test
 * hand-crafts a token that fails exactly one check.
 */
class AccessTokenIT extends IntegrationTest {

    @Autowired
    private SecretKeys keys;

    @ParameterizedTest
    @ValueSource(strings = {
        "/api/v1/users/me", "/api/v1/users/me/export", "/api/v1/users/someone",
    })
    void protectedEndpointsNeedAToken(String path) throws Exception {
        HttpResponse<String> response = call("GET", path, null, null);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(body(response).get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    void writesWithoutATokenAreRefused() throws Exception {
        assertThat(call("PATCH", "/api/v1/users/me", java.util.Map.of("bio", "x"), null).statusCode()).isEqualTo(401);
        assertThat(call("DELETE", "/api/v1/users/me", null, null).statusCode()).isEqualTo(401);
        assertThat(call("POST", "/api/v1/media/uploads", java.util.Map.of(), null).statusCode()).isEqualTo(401);
    }

    @Test
    void aCorrectlySignedTokenWorks() throws Exception {
        TestAccount me = signUp();
        String token = sign(header("HS256"), claims(me.id(), "liftboard", "liftboard-app", future()), keys.tokenSigningKey());

        assertThat(call("GET", "/api/v1/users/me", null, token).statusCode()).isEqualTo(200);
    }

    @Test
    void anExpiredTokenIsRefused() throws Exception {
        TestAccount me = signUp();
        String token = sign(header("HS256"),
                claims(me.id(), "liftboard", "liftboard-app", Instant.now().minusSeconds(120).getEpochSecond()),
                keys.tokenSigningKey());

        assertThat(call("GET", "/api/v1/users/me", null, token).statusCode()).isEqualTo(401);
    }

    @Test
    void aTokenSignedWithAnotherKeyIsRefused() throws Exception {
        TestAccount me = signUp();
        byte[] otherKey = new byte[32];
        java.util.Arrays.fill(otherKey, (byte) 7);
        String token = sign(header("HS256"), claims(me.id(), "liftboard", "liftboard-app", future()), otherKey);

        assertThat(call("GET", "/api/v1/users/me", null, token).statusCode()).isEqualTo(401);
    }

    @Test
    void aTokenForAnotherAudienceOrIssuerIsRefused() throws Exception {
        TestAccount me = signUp();
        String otherAudience = sign(header("HS256"), claims(me.id(), "liftboard", "another-app", future()),
                keys.tokenSigningKey());
        String otherIssuer = sign(header("HS256"), claims(me.id(), "someone-else", "liftboard-app", future()),
                keys.tokenSigningKey());

        assertThat(call("GET", "/api/v1/users/me", null, otherAudience).statusCode()).isEqualTo(401);
        assertThat(call("GET", "/api/v1/users/me", null, otherIssuer).statusCode()).isEqualTo(401);
    }

    @Test
    void anUnsignedTokenIsRefused() throws Exception {
        TestAccount me = signUp();
        String unsigned = b64("{\"alg\":\"none\",\"typ\":\"JWT\"}") + "."
                + b64(claims(me.id(), "liftboard", "liftboard-app", future())) + ".";

        assertThat(call("GET", "/api/v1/users/me", null, unsigned).statusCode()).isEqualTo(401);
    }

    @Test
    void anAccessTokenCannotBeUsedAsARefreshToken() throws Exception {
        TestAccount me = signUp();

        HttpResponse<String> response = call("POST", "/api/v1/auth/refresh",
                java.util.Map.of("refreshToken", me.accessToken()), null);

        // Refused either as malformed (a JWT is longer than any refresh token) or as unknown.
        assertThat(response.statusCode()).isIn(400, 401);
        assertThat(response.body()).doesNotContain("accessToken");
    }

    private static long future() {
        return Instant.now().plusSeconds(600).getEpochSecond();
    }

    private static String header(String alg) {
        return "{\"alg\":\"" + alg + "\",\"typ\":\"JWT\",\"kid\":\"k1\"}";
    }

    private static String claims(UUID subject, String issuer, String audience, long expiresAt) {
        long now = Instant.now().getEpochSecond();
        return "{\"sub\":\"" + subject + "\",\"iss\":\"" + issuer + "\",\"aud\":" + List.of("\"" + audience + "\"")
                + ",\"iat\":" + now + ",\"exp\":" + expiresAt + "}";
    }

    private static String sign(String header, String claims, byte[] key) throws Exception {
        String signingInput = b64(header) + "." + b64(claims);
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key, "HmacSHA256"));
        return signingInput + "." + Base64.getUrlEncoder().withoutPadding()
                .encodeToString(mac.doFinal(signingInput.getBytes(StandardCharsets.US_ASCII)));
    }

    private static String b64(String json) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(json.getBytes(StandardCharsets.UTF_8));
    }
}
