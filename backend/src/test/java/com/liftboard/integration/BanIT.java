package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.auth.domain.StaffRole;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Phase 5's definition of done, part two: "a banned user's sessions are revoked immediately"
 * (docs/PLAN.md section 10), plus the ban decisions of 2026-11-30: a ban hides the person's profile,
 * posts, comments and board rows, nothing is deleted, and lifting it restores everything.
 */
class BanIT extends ModerationTestSupport {

    @Test
    void aBanEndsEverySessionAtOnce() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount bob = signUp();
        assertThat(call("GET", "/api/v1/users/me", null, bob.accessToken()).statusCode()).isEqualTo(200);

        adminAction(moderator, "/users/" + bob.id() + "/ban", Map.of("reason", "spam bot"));

        // The very next request with the old access token fails, without waiting for it to expire.
        assertThat(call("GET", "/api/v1/users/me", null, bob.accessToken()).statusCode()).isEqualTo(401);
        // The refresh token is revoked too.
        HttpResponse<String> refresh = call("POST", "/api/v1/auth/refresh", Map.of("refreshToken", bob.refreshToken()),
                null);
        assertThat(refresh.statusCode()).isEqualTo(401);
        assertThat(jdbc.sql("SELECT count(*) FROM refresh_tokens WHERE user_id = :id AND revoked_at IS NULL")
                .param("id", bob.id()).query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT revoke_reason FROM refresh_tokens WHERE user_id = :id")
                .param("id", bob.id()).query(String.class).list()).containsOnly("BANNED");
        // Signing in again says why, but only to someone who knows the password.
        HttpResponse<String> login = call("POST", "/api/v1/auth/login",
                Map.of("email", bob.email(), "password", PASSWORD), null);
        assertThat(login.statusCode()).isEqualTo(403);
        assertThat(body(login).get("code").asString()).isEqualTo("ACCOUNT_SUSPENDED");
        assertThat(body(login).get("detail").asString()).endsWith("To appeal, email support@liftboard.invalid.");
        HttpResponse<String> wrongPassword = call("POST", "/api/v1/auth/login",
                Map.of("email", bob.email(), "password", "not the password"), null);
        assertThat(wrongPassword.statusCode()).isEqualTo(401);

        assertThat(auditCount("USER_BANNED", moderator.account().id(), bob.id())).isEqualTo(1);
        assertThat(emails.await(bob.email(), "suspended").body()).contains("suspended", "write to support@liftboard.invalid");
    }

    @Test
    void aBanHidesEverythingAndUnbanningRestoresIt() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount bob = signUp();
        TestAccount alice = signUp();
        UUID gym = Fixtures.gym(jdbc, "Ban Gym " + UUID.randomUUID());
        follow(alice, bob.username());
        logLift(bob, gym, "SQUAT", "150", 1);
        String bobPost = textPost(bob, "bob was here " + UUID.randomUUID(), gym).get("id").asString();
        String alicePost = textPost(alice, "alice post " + UUID.randomUUID(), gym).get("id").asString();
        HttpResponse<String> comment = call("POST", "/api/v1/posts/" + alicePost + "/comments",
                Map.of("body", "nice one"), bob.accessToken());
        assertThat(comment.statusCode()).isEqualTo(201);
        assertVisible(alice, bob, gym, bobPost, alicePost, true);

        adminAction(moderator, "/users/" + bob.id() + "/ban", Map.of("reason", "harassment"));
        assertVisible(alice, bob, gym, bobPost, alicePost, false);
        // Nothing was deleted.
        assertThat(jdbc.sql("SELECT count(*) FROM posts WHERE user_id = :id").param("id", bob.id())
                .query(Integer.class).single()).isEqualTo(1);
        assertThat(jdbc.sql("SELECT count(*) FROM lifts WHERE user_id = :id").param("id", bob.id())
                .query(Integer.class).single()).isEqualTo(1);
        // The moderator still sees the account.
        assertThat(adminRead(moderator, "/users/" + bob.id()).get("account").get("bannedAt").isNull()).isFalse();

        adminAction(moderator, "/users/" + bob.id() + "/unban", Map.of());
        assertVisible(alice, bob, gym, bobPost, alicePost, true);
        assertThat(auditCount("USER_UNBANNED", moderator.account().id(), bob.id())).isEqualTo(1);
        // Bob signs in again.
        assertThat(call("POST", "/api/v1/auth/login", Map.of("email", bob.email(), "password", PASSWORD), null)
                .statusCode()).isEqualTo(200);
    }

    @Test
    void banningTwiceOrBanningYourselfIsRefused() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount bob = signUp();
        adminAction(moderator, "/users/" + bob.id() + "/ban", Map.of("reason", "spam"));
        assertThat(admin(moderator, "POST", "/users/" + bob.id() + "/ban", Map.of("reason", "again")).statusCode())
                .isEqualTo(409);
        assertThat(admin(moderator, "POST", "/users/" + moderator.account().id() + "/ban", Map.of("reason", "me"))
                .statusCode()).isEqualTo(400);
        assertThat(admin(moderator, "POST", "/users/" + bob.id() + "/ban", Map.of("reason", "")).statusCode())
                .isEqualTo(400);
        assertThat(admin(moderator, "POST", "/users/" + UUID.randomUUID() + "/unban", Map.of()).statusCode())
                .isEqualTo(404);
        assertThat(auditCount("USER_BANNED", moderator.account().id(), bob.id())).isEqualTo(1);
    }

    @Test
    void aBannedStaffMemberLosesTheAdminPageToo() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        Staff other = staff(StaffRole.MODERATOR);
        adminAction(moderator, "/users/" + other.account().id() + "/ban", Map.of("reason", "rogue moderator"));
        assertThat(admin(other, "GET", "/overview", null).statusCode()).isEqualTo(401);
        assertThat(staffSignIn(other.account().email(), PASSWORD, currentCode(other.secret())).statusCode())
                .isEqualTo(401);
    }

    private void assertVisible(TestAccount viewer, TestAccount bob, UUID gym, String bobPost, String alicePost,
            boolean visible) throws Exception {
        assertThat(status(viewer, "/api/v1/users/" + bob.username())).isEqualTo(visible ? 200 : 404);
        assertThat(status(viewer, "/api/v1/posts/" + bobPost)).isEqualTo(visible ? 200 : 404);
        assertThat(postIds(read(viewer, "/api/v1/feed?tab=FOLLOWING")).contains(bobPost)).isEqualTo(visible);
        assertThat(commentAuthors(read(viewer, "/api/v1/posts/" + alicePost + "/comments")).contains(bob.username()))
                .isEqualTo(visible);
        assertThat(boardUsernames(read(viewer, "/api/v1/gyms/" + gym + "/leaderboard?board=SQUAT"))
                .contains(bob.username())).isEqualTo(visible);
        assertThat(searchUsernames(read(viewer, "/api/v1/users/search?q=" + bob.username())).contains(bob.username()))
                .isEqualTo(visible);
    }

    private static List<String> commentAuthors(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.get("comments").forEach(c -> names.add(c.get("author").get("username").asString()));
        return names;
    }

    private static List<String> boardUsernames(JsonNode board) {
        List<String> names = new ArrayList<>();
        board.get("rows").forEach(r -> names.add(r.get("lifter").get("username").asString()));
        return names;
    }

    private static List<String> searchUsernames(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.get("people").forEach(p -> names.add(p.get("username").asString()));
        return names;
    }
}
