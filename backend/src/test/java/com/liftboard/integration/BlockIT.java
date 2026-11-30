package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Phase 4's definition of done: a blocked user is invisible in every endpoint, in both directions
 * (docs/PLAN.md sections 5.5 and 14.1). The one exception, decided by the product owner, is gym
 * boards: the row stays, so ranks and "Beat this" stay honest, but its profile cannot be opened
 * (docs/adr/0012).
 */
class BlockIT extends SocialTestSupport {

    private TestAccount alice;
    private TestAccount bob;
    private TestAccount carol;
    private UUID gym;
    private double lat;
    private double lon;
    private String bobsPost;
    private String alicesPost;
    private String carolsPost;

    @BeforeEach
    void setUp() throws Exception {
        alice = signUp();
        bob = signUp();
        carol = signUp();
        lat = -30 + Math.random() * 60;
        lon = -150 + Math.random() * 300;
        gym = Fixtures.gymAt(jdbc, "Block IT " + UUID.randomUUID(), lat, lon);
        logLift(alice, gym, "SQUAT", "100", 1);
        logLift(bob, gym, "SQUAT", "200", 1);
        logLift(carol, gym, "SQUAT", "150", 1);
        follow(alice, bob.username());
        follow(bob, alice.username());
        follow(bob, carol.username());
        follow(alice, carol.username());
        bobsPost = textPost(bob, "bob at the gym", gym).get("id").asString();
        alicesPost = textPost(alice, "alice at the gym", gym).get("id").asString();
        carolsPost = textPost(carol, "carol at the gym", gym).get("id").asString();
        comment(bob, carolsPost, "from bob");
        comment(alice, carolsPost, "from alice");
    }

    @Test
    void aBlockedUserIsInvisibleInEveryEndpointBothWays() throws Exception {
        block(alice, bob.username());

        assertInvisible(alice, bob, bobsPost);
        assertInvisible(bob, alice, alicesPost);
    }

    @Test
    void aBlockRemovesFollowsBothWaysAndUnblockingDoesNotBringThemBack() throws Exception {
        block(bob, alice.username());

        assertThat(jdbc.sql("SELECT count(*) FROM follows WHERE (follower_id = :a AND followee_id = :b)"
                        + " OR (follower_id = :b AND followee_id = :a)")
                .param("a", alice.id()).param("b", bob.id()).query(Integer.class).single()).isZero();
        assertThat(storedCounts(alice.id())).as("followers, following, friends").containsExactly(0, 1, 0);
        assertThat(usernames(read(bob, "/api/v1/users/me/blocks"))).containsExactly(alice.username());
        assertThat(usernames(read(alice, "/api/v1/users/me/blocks"))).isEmpty();

        assertThat(call("DELETE", "/api/v1/users/" + alice.username() + "/block", null, bob.accessToken())
                .statusCode()).isEqualTo(204);

        assertThat(status(alice, "/api/v1/users/" + bob.username())).isEqualTo(200);
        assertThat(status(bob, "/api/v1/users/" + alice.username())).isEqualTo(200);
        assertThat(read(alice, "/api/v1/users/" + bob.username() + "/relationship").get("following").asString())
                .isEqualTo("NONE");
        assertThat(usernames(read(bob, "/api/v1/users/me/blocks"))).isEmpty();
    }

    @Test
    void theBlockedPersonCanBlockBackWithoutLearningAnything() throws Exception {
        block(alice, bob.username());

        assertThat(call("POST", "/api/v1/users/" + alice.username() + "/block", null, bob.accessToken())
                .statusCode()).isEqualTo(204);
        assertThat(call("POST", "/api/v1/users/no_such_lifter_9/block", null, bob.accessToken()).statusCode())
                .isEqualTo(404);
    }

    @Test
    void boardsKeepABlockedLiftersRowButItsProfileCannotBeOpened() throws Exception {
        block(alice, bob.username());

        for (TestAccount viewer : List.of(alice, bob)) {
            TestAccount other = viewer == alice ? bob : alice;
            JsonNode board = read(viewer, "/api/v1/gyms/" + gym + "/leaderboard?board=SQUAT");
            assertThat(lifterOnBoard(board, other.username()).get("canOpenProfile").asBoolean()).isFalse();
            assertThat(lifterOnBoard(board, viewer.username()).get("canOpenProfile").asBoolean()).isTrue();
            assertThat(lifterOnBoard(board, carol.username()).get("canOpenProfile").asBoolean()).isTrue();
            assertThat(board.get("rows").size()).as("nobody disappears from the board").isEqualTo(3);
        }
        JsonNode records = read(alice, "/api/v1/gyms/" + gym + "/records");
        assertThat(records.get("records").get(0).get("lifter").get("username").asString()).isEqualTo(bob.username());
        assertThat(records.get("records").get(0).get("lifter").get("canOpenProfile").asBoolean()).isFalse();
        JsonNode beatThis = read(alice, "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=SQUAT");
        assertThat(beatThis.get("leader").get("lifter").get("username").asString()).isEqualTo(bob.username());
        assertThat(beatThis.get("leader").get("lifter").get("canOpenProfile").asBoolean()).isFalse();
        assertThat(read(carol, "/api/v1/gyms/" + gym + "/records").get("records").get(0).get("lifter")
                .get("canOpenProfile").asBoolean()).as("others are unaffected").isTrue();
    }

    /** Every read and action a viewer could use to see or reach the target, after a block. */
    private void assertInvisible(TestAccount viewer, TestAccount target, String targetsPost) throws Exception {
        String user = "/api/v1/users/" + target.username();
        for (String path : List.of(user, user + "/relationship", user + "/lifts", user + "/lift-stats",
                user + "/posts", user + "/followers", user + "/following", "/api/v1/posts/" + targetsPost,
                "/api/v1/posts/" + targetsPost + "/comments")) {
            assertThat(status(viewer, path)).as(viewer.username() + " GET " + path).isEqualTo(404);
        }
        assertThat(call("POST", user + "/follow", null, viewer.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("DELETE", user + "/follow", null, viewer.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts/" + targetsPost + "/like", null, viewer.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts/" + targetsPost + "/comments", Map.of("body", "hi"),
                viewer.accessToken()).statusCode()).isEqualTo(404);

        List<String> feedAuthors = new ArrayList<>();
        for (String tab : List.of("FOLLOWING", "FRIENDS", "NEARBY")) {
            read(viewer, "/api/v1/feed?tab=" + tab + "&latitude=" + lat + "&longitude=" + lon).get("posts")
                    .forEach(p -> feedAuthors.add(p.get("author").get("username").asString()));
        }
        assertThat(feedAuthors).as("feed").doesNotContain(target.username()).contains(carol.username());

        assertThat(usernames(read(viewer, "/api/v1/users/search?q=" + target.username()))).isEmpty();
        List<String> suggested = new ArrayList<>();
        read(viewer, "/api/v1/users/suggestions").get("suggestions")
                .forEach(s -> suggested.add(s.get("lifter").get("username").asString()));
        assertThat(suggested).doesNotContain(target.username());

        List<String> commenters = new ArrayList<>();
        read(viewer, "/api/v1/posts/" + carolsPost + "/comments").get("comments")
                .forEach(c -> commenters.add(c.get("author").get("username").asString()));
        assertThat(commenters).containsExactly(viewer.username());

        assertThat(usernames(read(viewer, "/api/v1/users/" + carol.username() + "/followers")))
                .doesNotContain(target.username()).contains(viewer.username());
        assertThat(usernames(read(viewer, "/api/v1/users/" + viewer.username() + "/followers")))
                .doesNotContain(target.username());
        assertThat(usernames(read(viewer, "/api/v1/users/" + viewer.username() + "/following")))
                .doesNotContain(target.username());
    }

    private void comment(TestAccount who, String postId, String text) throws Exception {
        assertThat(call("POST", "/api/v1/posts/" + postId + "/comments", Map.of("body", text), who.accessToken())
                .statusCode()).isEqualTo(201);
    }

    private static JsonNode lifterOnBoard(JsonNode board, String username) {
        for (JsonNode row : board.get("rows")) {
            if (row.get("lifter").get("username").asString().equals(username)) {
                return row.get("lifter");
            }
        }
        throw new AssertionError(username + " is not on the board");
    }
}
