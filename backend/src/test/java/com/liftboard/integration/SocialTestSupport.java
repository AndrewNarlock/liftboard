package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/** API helpers shared by the Phase 4 tests: lifts, follows, blocks, posts and reading lists. */
abstract class SocialTestSupport extends IntegrationTest {

    @Autowired
    protected JdbcClient jdbc;

    /** Logs a lift through the API (recording a body weight first) and returns its id. */
    protected UUID logLift(TestAccount account, UUID gymId, String type, String weightKg, int reps) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gymId", gymId.toString());
        body.put("liftType", type);
        body.put("weightKg", new BigDecimal(weightKg));
        body.put("reps", reps);
        body.put("bodyWeightKg", new BigDecimal("80"));
        HttpResponse<String> response = call("POST", "/api/v1/lifts", body, account.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return UUID.fromString(body(response).get("id").asString());
    }

    /** Follows someone and returns the relationship. */
    protected JsonNode follow(TestAccount who, String username) throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/users/" + username + "/follow", null, who.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    /** Blocks someone. */
    protected void block(TestAccount who, String username) throws Exception {
        assertThat(call("POST", "/api/v1/users/" + username + "/block", null, who.accessToken()).statusCode())
                .isEqualTo(204);
    }

    /** Makes a profile followers-only or public. */
    protected void setVisibility(TestAccount who, String visibility) throws Exception {
        HttpResponse<String> response = call("PATCH", "/api/v1/users/me", Map.of("profileVisibility", visibility),
                who.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
    }

    /** Makes a text post, optionally about a gym, with the default audience, and returns it. */
    protected JsonNode textPost(TestAccount who, String text, UUID gymId) throws Exception {
        return textPost(who, text, gymId, null);
    }

    /** Makes a text post, optionally about a gym and with an audience, and returns it. */
    protected JsonNode textPost(TestAccount who, String text, UUID gymId, String audience) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("body", text);
        if (gymId != null) {
            body.put("gymId", gymId.toString());
        }
        if (audience != null) {
            body.put("audience", audience);
        }
        HttpResponse<String> response = call("POST", "/api/v1/posts", body, who.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response);
    }

    /** Posts one of the account's lifts and returns the post. */
    protected JsonNode recordPost(TestAccount who, UUID liftId, String caption) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("liftId", liftId.toString());
        if (caption != null) {
            body.put("body", caption);
        }
        HttpResponse<String> response = call("POST", "/api/v1/posts", body, who.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response);
    }

    /** Reads a page (a GET returning 200) and returns its body. */
    protected JsonNode read(TestAccount who, String path) throws Exception {
        HttpResponse<String> response = call("GET", path, null, who.accessToken());
        assertThat(response.statusCode()).as(path + " " + response.body()).isEqualTo(200);
        return body(response);
    }

    /** The status a GET answers. */
    protected int status(TestAccount who, String path) throws Exception {
        return call("GET", path, null, who.accessToken()).statusCode();
    }

    /** The usernames in a list of people ({@code people}). */
    protected static List<String> usernames(JsonNode page) {
        List<String> names = new ArrayList<>();
        page.get("people").forEach(p -> names.add(p.get("username").asString()));
        return names;
    }

    /** The post ids in a page of posts ({@code posts}). */
    protected static List<String> postIds(JsonNode page) {
        List<String> ids = new ArrayList<>();
        page.get("posts").forEach(p -> ids.add(p.get("id").asString()));
        return ids;
    }

    /** A fixture user (who cannot sign in) with a username, public by default. */
    protected UUID fixtureUser(boolean publicProfile) {
        UUID id = Fixtures.user(jdbc, com.liftboard.users.domain.Division.OPEN, true, false);
        if (!publicProfile) {
            Fixtures.visibility(jdbc, id, "FOLLOWERS");
        }
        return id;
    }

    /** Stored follow counts, as {followers, following, friends}. */
    protected int[] storedCounts(UUID userId) {
        return jdbc.sql("SELECT followers_count, following_count, friends_count FROM users WHERE id = :id")
                .param("id", userId)
                .query((rs, row) -> new int[] {rs.getInt(1), rs.getInt(2), rs.getInt(3)})
                .single();
    }
}
