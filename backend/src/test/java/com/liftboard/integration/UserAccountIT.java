package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.common.audit.AuditLog;
import com.liftboard.users.repository.UserRepository;
import com.liftboard.users.service.AccountPurgeJob;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Profiles, settings, avatars, data export and account deletion, with the authorization rule from
 * docs/PLAN.md section 7: user B can never read or change user A's private data.
 */
class UserAccountIT extends IntegrationTest {

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private UserRepository users;

    @Autowired
    private AuditLog audit;

    // --- Profile -----------------------------------------------------------------------------

    @Test
    void myProfileHasMyPrivateFieldsAndSensibleDefaults() throws Exception {
        TestAccount me = signUp();

        JsonNode profile = body(call("GET", "/api/v1/users/me", null, me.accessToken()));

        assertThat(profile.get("id").asString()).isEqualTo(me.id().toString());
        assertThat(profile.get("birthDate").asString()).isEqualTo(LocalDate.now().minusYears(30).toString());
        assertThat(profile.get("unitPreference").asString()).isEqualTo("KG");
        assertThat(profile.get("profileVisibility").asString()).isEqualTo("PUBLIC");
        assertThat(profile.get("showOnLeaderboards").asBoolean()).isTrue();
        assertThat(profile.get("hideBodyStats").asBoolean()).isFalse();
    }

    @Test
    void patchChangesOnlyTheFieldsSentAndCleansText() throws Exception {
        TestAccount me = signUp();
        Map<String, Object> changes = new HashMap<>();
        changes.put("displayName", "  Sam ‮the lifter\u0007 ");
        changes.put("bio", "Squats daily.\r\nPulls on Sundays.");
        changes.put("unitPreference", "LB");
        changes.put("heightCm", 180);
        changes.put("profileVisibility", "FOLLOWERS");

        HttpResponse<String> response = call("PATCH", "/api/v1/users/me", changes, me.accessToken());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode profile = body(response);
        assertThat(profile.get("displayName").asString()).isEqualTo("Sam the lifter");
        assertThat(profile.get("bio").asString()).isEqualTo("Squats daily.\nPulls on Sundays.");
        assertThat(profile.get("unitPreference").asString()).isEqualTo("LB");
        assertThat(profile.get("heightCm").asInt()).isEqualTo(180);
        assertThat(profile.get("profileVisibility").asString()).isEqualTo("FOLLOWERS");
        assertThat(profile.get("division").asString()).as("unchanged").isEqualTo("OPEN");

        JsonNode cleared = body(call("PATCH", "/api/v1/users/me", Map.of("bio", ""), me.accessToken()));
        assertThat(cleared.has("bio") && !cleared.get("bio").isNull()).isFalse();
    }

    @Test
    void patchRejectsBadValuesAndUnknownFields() throws Exception {
        TestAccount me = signUp();

        HttpResponse<String> tooYoung = call("PATCH", "/api/v1/users/me",
                Map.of("birthDate", LocalDate.now().minusYears(10).toString()), me.accessToken());
        HttpResponse<String> tooTall = call("PATCH", "/api/v1/users/me", Map.of("heightCm", 400), me.accessToken());
        HttpResponse<String> longName = call("PATCH", "/api/v1/users/me",
                Map.of("displayName", "x".repeat(51)), me.accessToken());
        HttpResponse<String> unknown = call("PATCH", "/api/v1/users/me", Map.of("email", "new@example.com"),
                me.accessToken());

        assertThat(tooYoung.statusCode()).isEqualTo(400);
        assertThat(tooTall.statusCode()).isEqualTo(400);
        assertThat(longName.statusCode()).isEqualTo(400);
        assertThat(unknown.statusCode()).as("email cannot be changed here").isEqualTo(400);
        assertThat(body(unknown).get("code").asString()).isEqualTo("MALFORMED_REQUEST");
    }

    @Test
    void bodyWeightIsSavedAndShownOnlyToTheOwner() throws Exception {
        TestAccount me = signUp();
        TestAccount other = signUp();

        HttpResponse<String> saved = call("POST", "/api/v1/users/me/body-weight", Map.of("weightKg", 82.5),
                me.accessToken());

        assertThat(saved.statusCode()).isEqualTo(201);
        assertThat(body(call("GET", "/api/v1/users/me", null, me.accessToken())).get("bodyWeightKg").decimalValue())
                .isEqualByComparingTo("82.50");
        String asSeenByOther = call("GET", "/api/v1/users/" + me.username(), null, other.accessToken()).body();
        assertThat(asSeenByOther).doesNotContain("82.5", "birthDate", "heightCm", "bodyWeight", me.email());
    }

    @Test
    void bodyWeightOutOfRangeOrInTheFutureIsRefused() throws Exception {
        TestAccount me = signUp();

        assertThat(call("POST", "/api/v1/users/me/body-weight", Map.of("weightKg", 20), me.accessToken()).statusCode())
                .isEqualTo(400);
        assertThat(call("POST", "/api/v1/users/me/body-weight",
                Map.of("weightKg", 80, "recordedAt", Instant.now().plus(Duration.ofDays(1)).toString()),
                me.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void anotherUsersPublicProfileHasNoPrivateFields() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        call("PATCH", "/api/v1/users/me", Map.of("bio", "Hello", "heightCm", 170), alice.accessToken());

        HttpResponse<String> response = call("GET", "/api/v1/users/" + alice.username().toUpperCase(), null,
                bob.accessToken());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode profile = body(response);
        assertThat(profile.get("bio").asString()).isEqualTo("Hello");
        assertThat(profile.get("isPrivate").asBoolean()).isFalse();
        assertThat(profile.get("isSelf").asBoolean()).isFalse();
        assertThat(profile.has("email")).isFalse();
        assertThat(profile.has("birthDate")).isFalse();
        assertThat(profile.has("heightCm")).isFalse();
    }

    @Test
    void aFollowersOnlyProfileShowsOthersOnlyNameAndAvatar() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        call("PATCH", "/api/v1/users/me", Map.of("bio", "Secret bio", "profileVisibility", "FOLLOWERS"),
                alice.accessToken());

        JsonNode asBob = body(call("GET", "/api/v1/users/" + alice.username(), null, bob.accessToken()));
        JsonNode asAlice = body(call("GET", "/api/v1/users/" + alice.username(), null, alice.accessToken()));

        assertThat(asBob.get("isPrivate").asBoolean()).isTrue();
        assertThat(asBob.has("bio") && !asBob.get("bio").isNull()).isFalse();
        assertThat(asBob.has("division") && !asBob.get("division").isNull()).isFalse();
        assertThat(asAlice.get("isPrivate").asBoolean()).isFalse();
        assertThat(asAlice.get("bio").asString()).isEqualTo("Secret bio");
    }

    @Test
    void anUnknownUsernameIs404() throws Exception {
        TestAccount me = signUp();

        assertThat(call("GET", "/api/v1/users/nobody_" + UUID.randomUUID().toString().substring(0, 8), null,
                me.accessToken()).statusCode()).isEqualTo(404);
    }

    // --- Avatar ------------------------------------------------------------------------------

    @Test
    void anAvatarUploadIsReencodedAndServedFromASignedUrl() throws Exception {
        TestAccount me = signUp();
        byte[] photo = jpeg(1200, 900);

        String uploadId = uploadToStorage(me, photo, "image/jpeg");
        HttpResponse<String> set = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());

        assertThat(set.statusCode()).isEqualTo(200);
        String avatarUrl = body(set).get("avatarUrl").asString();
        assertThat(avatarUrl).startsWith("/api/v1/media/local/media/avatars/" + me.id() + "/");
        HttpResponse<byte[]> image = HTTP_BYTES(avatarUrl);
        assertThat(image.statusCode()).isEqualTo(200);
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(image.body()));
        assertThat(decoded.getWidth()).isEqualTo(512);
        assertThat(decoded.getHeight()).isEqualTo(512);
        assertThat(get(avatarUrl.replaceAll("sig=[0-9a-f]+", "sig=" + "0".repeat(64))).statusCode())
                .as("a tampered signature is refused").isEqualTo(403);
    }

    @Test
    void anUploadUrlAcceptsOnlyTheSignedSizeAndType() throws Exception {
        TestAccount me = signUp();
        byte[] photo = jpeg(300, 300);
        JsonNode ticket = body(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/jpeg", "sizeBytes", photo.length), me.accessToken()));
        String url = ticket.get("url").asString();

        HttpResponse<String> wrongType = send(HttpRequest.newBuilder(uri(url)).header("Content-Type", "image/png")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(photo)));
        byte[] bigger = new byte[photo.length + 10];
        HttpResponse<String> wrongSize = send(HttpRequest.newBuilder(uri(url)).header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bigger)));

        assertThat(wrongType.statusCode()).isEqualTo(403);
        assertThat(wrongSize.statusCode()).isEqualTo(403);
    }

    @Test
    void uploadsOfTheWrongTypeOrSizeAreRefusedUpFront() throws Exception {
        TestAccount me = signUp();

        assertThat(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/gif", "sizeBytes", 1000), me.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", "image/jpeg", "sizeBytes", 6 * 1024 * 1024),
                me.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void aFileThatIsNotAnImageIsRejectedAndCannotBeRetried() throws Exception {
        TestAccount me = signUp();
        byte[] notAnImage = "this is not a jpeg, just text pretending".getBytes();

        String uploadId = uploadToStorage(me, notAnImage, "image/jpeg");
        HttpResponse<String> first = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());
        HttpResponse<String> retry = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadId),
                me.accessToken());

        assertThat(first.statusCode()).isEqualTo(400);
        assertThat(retry.statusCode()).isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT status FROM media_uploads WHERE id = ?::uuid", String.class, uploadId))
                .isEqualTo("REJECTED");
    }

    @Test
    void userBCannotUseUserAsUpload() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        String alicesUpload = uploadToStorage(alice, jpeg(300, 300), "image/jpeg");

        HttpResponse<String> response = call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", alicesUpload),
                bob.accessToken());

        assertThat(response.statusCode()).as("404, so existence is not revealed").isEqualTo(404);
        assertThat(jdbc.queryForObject("SELECT status FROM media_uploads WHERE id = ?::uuid", String.class,
                alicesUpload)).isEqualTo("PENDING");
        assertThat(call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", alicesUpload), alice.accessToken())
                .statusCode()).as("Alice can still use it").isEqualTo(200);
    }

    @Test
    void removingTheAvatarClearsIt() throws Exception {
        TestAccount me = signUp();
        call("PUT", "/api/v1/users/me/avatar", Map.of("uploadId", uploadToStorage(me, jpeg(200, 200), "image/jpeg")),
                me.accessToken());

        JsonNode profile = body(call("DELETE", "/api/v1/users/me/avatar", null, me.accessToken()));

        assertThat(profile.has("avatarUrl") && !profile.get("avatarUrl").isNull()).isFalse();
    }

    // --- Export and deletion -----------------------------------------------------------------

    @Test
    void theExportHoldsMyDataButNoSecrets() throws Exception {
        TestAccount me = signUp();
        call("POST", "/api/v1/users/me/body-weight", Map.of("weightKg", 90), me.accessToken());

        HttpResponse<String> response = call("GET", "/api/v1/users/me/export", null, me.accessToken());

        assertThat(response.statusCode()).isEqualTo(200);
        JsonNode export = body(response);
        assertThat(export.get("profile").get("email").asString()).isEqualTo(me.email());
        assertThat(export.get("bodyWeight")).hasSize(1);
        assertThat(export.get("other").get("signIn").get("methods").get(0).get("provider").asString())
                .isEqualTo("PASSWORD");
        assertThat(export.get("other").get("signIn").get("activeSessions")).isNotEmpty();
        assertThat(response.body()).doesNotContain("argon2", me.refreshToken(), "token_hash", "passwordHash");
    }

    @Test
    void deletingTheAccountWipesItSignsOutEverywhereAndFreesTheUsernameAndEmail() throws Exception {
        TestAccount me = signUp();
        call("POST", "/api/v1/users/me/body-weight", Map.of("weightKg", 75), me.accessToken());

        assertThat(call("DELETE", "/api/v1/users/me", null, me.accessToken()).statusCode()).isEqualTo(204);

        assertThat(call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", me.refreshToken()), null).statusCode())
                .isEqualTo(401);
        assertThat(call("POST", "/api/v1/auth/login", Map.of("email", me.email(), "password", PASSWORD), null)
                .statusCode()).isEqualTo(401);
        assertThat(call("GET", "/api/v1/users/me", null, me.accessToken()).statusCode())
                .as("a still-valid access token for a deleted account is refused").isEqualTo(401);
        Map<String, Object> row = jdbc.queryForMap(
                "SELECT email, username, birth_date, deleted_at FROM users WHERE id = ?", me.id());
        assertThat(row.get("email")).isNull();
        assertThat(row.get("birth_date")).isNull();
        assertThat((String) row.get("username")).startsWith("deleted_");
        assertThat(row.get("deleted_at")).isNotNull();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM body_weight_log WHERE user_id = ?", Long.class, me.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM auth_identities WHERE user_id = ?", Long.class, me.id()))
                .isZero();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'ACCOUNT_DELETED' AND actor_id = ?",
                Long.class, me.id())).isEqualTo(1);
        emails.await(me.email(), "account was deleted");
        assertThat(body(call("GET", "/api/v1/auth/username-availability?username=" + me.username(), null, null))
                .get("available").asBoolean()).isTrue();
    }

    @Test
    void thePurgeJobRemovesAccountsDeletedMoreThanThirtyDaysAgo() throws Exception {
        TestAccount old = signUp();
        TestAccount recent = signUp();
        call("DELETE", "/api/v1/users/me", null, old.accessToken());
        call("DELETE", "/api/v1/users/me", null, recent.accessToken());
        jdbc.update("UPDATE users SET deleted_at = now() - interval '31 days' WHERE id = ?", old.id());

        // The job runs in the worker; here it is called directly with the real repositories.
        int purged = new AccountPurgeJob(users, audit, Clock.fixed(Instant.now(), ZoneOffset.UTC)).purgeExpiredAccounts();

        assertThat(purged).isGreaterThanOrEqualTo(1);
        assertThat(users.existsById(old.id())).isFalse();
        assertThat(users.existsById(recent.id())).isTrue();
        assertThat(jdbc.queryForObject("SELECT count(*) FROM audit_log WHERE action = 'ACCOUNT_PURGED' AND target_id = ?",
                Long.class, old.id().toString())).isEqualTo(1);
    }

    @Test
    void theAuditLogIsAppendOnly() throws Exception {
        TestAccount me = signUp();
        call("POST", "/api/v1/auth/logout-all", null, me.accessToken());

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("UPDATE audit_log SET action = 'X'"))
                .hasMessageContaining("append-only");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update("DELETE FROM audit_log"))
                .hasMessageContaining("append-only");
        String ipHash = jdbc.queryForObject(
                "SELECT ip_hash FROM audit_log WHERE action = 'LOGOUT_ALL' AND actor_id = ?", String.class, me.id());
        assertThat(ipHash).hasSize(64).doesNotContain(clientIp);
    }

    // --- Helpers -----------------------------------------------------------------------------

    private String uploadToStorage(TestAccount account, byte[] bytes, String contentType) throws Exception {
        HttpResponse<String> created = call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "AVATAR", "contentType", contentType, "sizeBytes", bytes.length),
                account.accessToken());
        assertThat(created.statusCode()).isEqualTo(201);
        JsonNode ticket = body(created);
        assertThat(ticket.get("method").asString()).isEqualTo("PUT");
        HttpResponse<String> put = send(HttpRequest.newBuilder(uri(ticket.get("url").asString()))
                .header("Content-Type", contentType)
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes)));
        assertThat(put.statusCode()).isEqualTo(200);
        return ticket.get("uploadId").asString();
    }

    private HttpResponse<byte[]> HTTP_BYTES(String path) throws Exception {
        return java.net.http.HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri(path)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
    }

    private static byte[] jpeg(int width, int height) throws Exception {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.ORANGE);
        g.fillRect(0, 0, width, height);
        g.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "jpeg", out);
        return out.toByteArray();
    }
}
