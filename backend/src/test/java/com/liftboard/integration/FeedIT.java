package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.users.domain.Audience;
import com.liftboard.users.domain.FollowState;
import com.liftboard.users.domain.ProfileVisibility;
import com.liftboard.users.domain.Relationship;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import tools.jackson.databind.JsonNode;

/**
 * Posts, the feed tabs, likes and comments end to end (docs/PLAN.md sections 5.5, 6.4 and 14),
 * including the authorization cases: user B can never delete user A's post or comment, and never
 * sees a followers-only author's posts without following them.
 */
class FeedIT extends SocialTestSupport {

    private TestAccount alice;
    private UUID gym;
    private double lat;
    private double lon;

    @BeforeEach
    void setUp() throws Exception {
        alice = signUp();
        lat = -40 + Math.random() * 80;
        lon = -160 + Math.random() * 320;
        gym = Fixtures.gymAt(jdbc, "Feed IT " + UUID.randomUUID(), lat, lon);
    }

    @Test
    void aRecordPostShowsTheLiftAndTheRankItReached() throws Exception {
        UUID rival = fixtureUser(true);
        Fixtures.lift(jdbc, rival, gym, com.liftboard.lifts.domain.LiftType.BENCH, "120", 1, "80", 30,
                com.liftboard.users.domain.Division.OPEN, com.liftboard.lifts.domain.VerificationStatus.UNVERIFIED,
                Instant.now().minus(1, ChronoUnit.DAYS));
        logLift(alice, gym, "BENCH", "100", 1);
        UUID best = logLift(alice, gym, "BENCH", "130", 1);

        JsonNode post = recordPost(alice, best, "  New gym record!  ");

        assertThat(post.get("kind").asString()).isEqualTo("RECORD");
        assertThat(post.get("body").asString()).isEqualTo("New gym record!");
        assertThat(post.get("gym").get("id").asString()).isEqualTo(gym.toString());
        JsonNode record = post.get("record");
        assertThat(record.get("liftType").asString()).isEqualTo("BENCH");
        assertThat(record.get("weightKg").decimalValue()).isEqualByComparingTo("130");
        assertThat(record.get("oldRank").asInt()).isEqualTo(2);
        assertThat(record.get("newRank").asInt()).isEqualTo(1);
        assertThat(post.get("isMine").asBoolean()).isTrue();
        assertThat(post.get("author").get("username").asString()).isEqualTo(alice.username());
        assertThat(post.has("authorId")).isFalse();
    }

    @Test
    void aLiftIsPostedAtMostOnceAndOnlyByItsLifter() throws Exception {
        UUID lift = logLift(alice, gym, "SQUAT", "100", 3);
        TestAccount bob = signUp();

        HttpResponse<String> notMine = call("POST", "/api/v1/posts", Map.of("liftId", lift.toString()), bob.accessToken());
        assertThat(notMine.statusCode()).isEqualTo(404);

        JsonNode first = recordPost(alice, lift, null);
        assertThat(first.get("record").get("oldRank").isNull()).as("first lift there").isTrue();
        assertThat(first.get("record").get("newRank").asInt()).isEqualTo(1);
        assertThat(call("POST", "/api/v1/posts", Map.of("liftId", lift.toString()), alice.accessToken()).statusCode())
                .isEqualTo(409);

        Map<String, Object> withGym = new LinkedHashMap<>();
        withGym.put("liftId", logLift(alice, gym, "SQUAT", "90", 1).toString());
        withGym.put("gymId", gym.toString());
        assertThat(call("POST", "/api/v1/posts", withGym, alice.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void deletingALiftDeletesItsRecordPost() throws Exception {
        UUID lift = logLift(alice, gym, "DEADLIFT", "180", 2);
        String postId = recordPost(alice, lift, "pull").get("id").asString();

        assertThat(call("DELETE", "/api/v1/lifts/" + lift, null, alice.accessToken()).statusCode()).isEqualTo(204);

        assertThat(status(alice, "/api/v1/posts/" + postId)).isEqualTo(404);
    }

    @Test
    void aTextPostNeedsSomethingInItAndChecksItsGym() throws Exception {
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "   "), alice.accessToken()).statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "x".repeat(1001)), alice.accessToken()).statusCode())
                .isEqualTo(400);
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "hi", "gymId", UUID.randomUUID().toString()),
                alice.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "hi", "authorId", UUID.randomUUID().toString()),
                alice.accessToken()).statusCode()).as("unknown fields are refused").isEqualTo(400);

        JsonNode post = textPost(alice, "Leg day\n‮done", gym);
        assertThat(post.get("body").asString()).as("invisible formatting removed").isEqualTo("Leg day\ndone");
        assertThat(post.get("kind").asString()).isEqualTo("TEXT");
        assertThat(post.get("record").isNull()).isTrue();
    }

    @Test
    void aPhotoPostIsReencodedAndItsPhotoIsDeletedWithThePost() throws Exception {
        String uploadId = uploadPhoto(alice, jpeg(2400, 1200));

        HttpResponse<String> created = call("POST", "/api/v1/posts", Map.of("photoUploadId", uploadId),
                alice.accessToken());

        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode post = body(created);
        String photoUrl = post.get("photoUrl").asString();
        HttpResponse<byte[]> photo = java.net.http.HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri(photoUrl)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(photo.statusCode()).isEqualTo(200);
        BufferedImage served = ImageIO.read(new java.io.ByteArrayInputStream(photo.body()));
        assertThat(served.getWidth()).isEqualTo(1600);
        assertThat(served.getHeight()).isEqualTo(800);
        assertThat(call("POST", "/api/v1/posts", Map.of("photoUploadId", uploadId), alice.accessToken()).statusCode())
                .as("an upload is used once").isEqualTo(404);

        TestAccount bob = signUp();
        assertThat(call("POST", "/api/v1/posts", Map.of("photoUploadId", uploadPhoto(alice, jpeg(300, 300))),
                bob.accessToken()).statusCode()).as("someone else's upload").isEqualTo(404);

        assertThat(call("DELETE", "/api/v1/posts/" + post.get("id").asString(), null, alice.accessToken()).statusCode())
                .isEqualTo(204);
        HttpResponse<byte[]> gone = java.net.http.HttpClient.newHttpClient()
                .send(HttpRequest.newBuilder(uri(photoUrl)).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(gone.statusCode()).isEqualTo(404);
    }

    @Test
    void theFollowingTabPagesThroughOwnAndFollowedPostsNewestFirstWithoutGaps() throws Exception {
        UUID followed = fixtureUser(true);
        UUID stranger = fixtureUser(true);
        Fixtures.follow(jdbc, alice.id(), followed, true);
        Instant base = Instant.now().minus(1, ChronoUnit.HOURS);
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            UUID author = i % 3 == 0 ? alice.id() : followed;
            expected.addFirst(Fixtures.textPost(jdbc, author, null, "post " + i, base.plusSeconds(i)).toString());
            Fixtures.textPost(jdbc, stranger, null, "stranger " + i, base.plusSeconds(i));
        }
        // Two posts at the same instant are still ordered, by id. PostgreSQL orders uuids by their
        // bytes, which is the order of their lowercase text (UUID.compareTo would compare signed longs).
        String tieA = Fixtures.textPost(jdbc, followed, null, "tie", base.plusSeconds(100)).toString();
        String tieB = Fixtures.textPost(jdbc, followed, null, "tie", base.plusSeconds(100)).toString();
        boolean aFirst = tieA.compareTo(tieB) < 0;
        expected.addFirst(aFirst ? tieA : tieB);
        expected.addFirst(aFirst ? tieB : tieA);

        List<String> seen = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = read(alice, "/api/v1/feed?tab=FOLLOWING" + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(page.get("posts").size()).isLessThanOrEqualTo(20);
            seen.addAll(postIds(page));
            cursor = page.hasNonNull("nextCursor") ? page.get("nextCursor").asString() : null;
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(expected);
        String followingCursor = read(alice, "/api/v1/feed?tab=FOLLOWING&limit=1").get("nextCursor").asString();
        assertThat(status(alice, "/api/v1/feed?tab=NEARBY&latitude=0&longitude=0&cursor=" + followingCursor))
                .as("a cursor from another tab").isEqualTo(400);
        assertThat(status(alice, "/api/v1/feed?tab=FOLLOWING&limit=0")).isEqualTo(400);
    }

    @Test
    void theFriendsTabShowsOnlyMutualFollows() throws Exception {
        UUID friend = fixtureUser(true);
        UUID oneWay = fixtureUser(true);
        Fixtures.follow(jdbc, alice.id(), friend, true);
        Fixtures.follow(jdbc, friend, alice.id(), true);
        Fixtures.follow(jdbc, alice.id(), oneWay, true);
        UUID friendsPost = Fixtures.textPost(jdbc, friend, null, "friend", Instant.now());
        UUID oneWayPost = Fixtures.textPost(jdbc, oneWay, null, "one way", Instant.now());
        String mine = textPost(alice, "mine", null).get("id").asString();

        assertThat(postIds(read(alice, "/api/v1/feed?tab=FRIENDS")))
                .contains(friendsPost.toString(), mine).doesNotContain(oneWayPost.toString());
        assertThat(postIds(read(alice, "/api/v1/feed?tab=FOLLOWING")))
                .contains(friendsPost.toString(), oneWayPost.toString(), mine);
    }

    @Test
    void theNearbyTabShowsPostsForEveryoneAboutGymsWithin25Km() throws Exception {
        UUID near = Fixtures.gymAt(jdbc, "Near " + UUID.randomUUID(), lat + 0.1, lon);   // about 11 km
        UUID far = Fixtures.gymAt(jdbc, "Far " + UUID.randomUUID(), lat + 0.4, lon);     // about 44 km
        UUID publicAuthor = fixtureUser(true);
        UUID privateAuthor = fixtureUser(false);
        UUID atNear = Fixtures.textPost(jdbc, publicAuthor, near, "near", Instant.now());
        UUID atFar = Fixtures.textPost(jdbc, publicAuthor, far, "far", Instant.now());
        UUID noGym = Fixtures.textPost(jdbc, publicAuthor, null, "nowhere", Instant.now());
        UUID followersNear = Fixtures.textPost(jdbc, publicAuthor, near, "FOLLOWERS", "followers", Instant.now());
        UUID privateNear = Fixtures.textPost(jdbc, privateAuthor, near, "FOLLOWERS", "private", Instant.now());

        List<String> nearby = postIds(read(alice, "/api/v1/feed?tab=NEARBY&latitude=" + lat + "&longitude=" + lon));

        assertThat(nearby).contains(atNear.toString())
                .doesNotContain(atFar.toString(), noGym.toString(), followersNear.toString(), privateNear.toString());
        Fixtures.follow(jdbc, alice.id(), publicAuthor, true);
        Fixtures.follow(jdbc, alice.id(), privateAuthor, true);
        assertThat(postIds(read(alice, "/api/v1/feed?tab=NEARBY&latitude=" + lat + "&longitude=" + lon)))
                .as("followers-only posts stay off Nearby, even for followers")
                .contains(atNear.toString())
                .doesNotContain(followersNear.toString(), privateNear.toString());
        assertThat(postIds(read(alice, "/api/v1/feed?tab=FOLLOWING")))
                .as("followers get them in Following")
                .contains(followersNear.toString(), privateNear.toString(), noGym.toString());

        assertThat(status(alice, "/api/v1/feed?tab=NEARBY&latitude=" + lat)).isEqualTo(400);
        assertThat(status(alice, "/api/v1/feed?tab=NEARBY&latitude=91&longitude=0")).isEqualTo(400);
    }

    @Test
    void withoutALocationNearbyUsesTheGymOfTheLatestLift() throws Exception {
        UUID publicAuthor = fixtureUser(true);
        UUID atGym = Fixtures.textPost(jdbc, publicAuthor, gym, "here", Instant.now());

        assertThat(read(alice, "/api/v1/feed?tab=NEARBY").get("posts").size()).as("no lifts, no location").isZero();

        logLift(alice, gym, "OHP", "50", 5);
        assertThat(postIds(read(alice, "/api/v1/feed?tab=NEARBY"))).contains(atGym.toString());
    }

    /**
     * The feed's SQL must agree with {@link Audience} (docs/adr/0013, 0014): for each profile
     * visibility, follow state and post audience, a post shows exactly when the rule says so, and on
     * Nearby only when it is also for everyone.
     */
    @ParameterizedTest
    @EnumSource(ProfileVisibility.class)
    void theFeedAgreesWithTheVisibilityRules(ProfileVisibility visibility) throws Exception {
        for (FollowState state : FollowState.values()) {
            for (boolean forEveryone : new boolean[] {true, false}) {
                UUID author = fixtureUser(visibility == ProfileVisibility.PUBLIC);
                if (state != FollowState.NONE) {
                    Fixtures.follow(jdbc, alice.id(), author, state == FollowState.ACCEPTED);
                }
                UUID post = Fixtures.textPost(jdbc, author, gym, forEveryone ? "PUBLIC" : "FOLLOWERS", "rule check",
                        Instant.now());
                Relationship relationship = new Relationship(state, FollowState.NONE, false, false);
                boolean activity = Audience.canSeeActivity(false, visibility, relationship);
                boolean expected = Audience.canSeePost(false, visibility, relationship, forEveryone);
                String label = visibility + " / " + state + " / " + (forEveryone ? "everyone" : "followers");

                List<String> nearby = postIds(read(alice, "/api/v1/feed?tab=NEARBY&latitude=" + lat + "&longitude="
                        + lon + "&limit=50"));
                assertThat(nearby.contains(post.toString())).as(label).isEqualTo(expected && forEveryone);
                assertThat(status(alice, "/api/v1/posts/" + post)).as(label).isEqualTo(expected ? 200 : 404);
                String profilePosts = "/api/v1/users/" + Fixtures.username(jdbc, author) + "/posts";
                assertThat(status(alice, profilePosts)).as(label).isEqualTo(activity ? 200 : 403);
                if (activity) {
                    assertThat(postIds(read(alice, profilePosts)).contains(post.toString())).as(label)
                            .isEqualTo(expected);
                }
            }
        }
    }

    @Test
    void aPostForEveryoneNeedsAGymAndAPublicProfile() throws Exception {
        HttpResponse<String> noGym = call("POST", "/api/v1/posts", Map.of("body", "hi", "audience", "PUBLIC"),
                alice.accessToken());
        assertThat(noGym.statusCode()).isEqualTo(400);
        assertThat(body(noGym).get("errors").get(0).get("field").asString()).isEqualTo("gymId");

        assertThat(textPost(alice, "at the gym", gym, "PUBLIC").get("audience").asString()).isEqualTo("PUBLIC");
        assertThat(textPost(alice, "just friends", gym, "FOLLOWERS").get("audience").asString())
                .isEqualTo("FOLLOWERS");
        assertThat(textPost(alice, "default with a gym", gym).get("audience").asString()).isEqualTo("PUBLIC");
        assertThat(textPost(alice, "default without", null).get("audience").asString()).isEqualTo("FOLLOWERS");
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "hi", "audience", "EVERYBODY"), alice.accessToken())
                .statusCode()).isEqualTo(400);

        UUID lift = logLift(alice, gym, "BENCH", "80", 3);
        HttpResponse<String> record = call("POST", "/api/v1/posts",
                Map.of("liftId", lift.toString(), "audience", "FOLLOWERS"), alice.accessToken());
        assertThat(record.statusCode()).as(record.body()).isEqualTo(201);
        assertThat(body(record).get("audience").asString()).isEqualTo("FOLLOWERS");
        assertThat(recordPost(alice, logLift(alice, gym, "BENCH", "85", 3), null).get("audience").asString())
                .as("a record post defaults to everyone on a public profile").isEqualTo("PUBLIC");

        setVisibility(alice, "FOLLOWERS");
        HttpResponse<String> privatePublic = call("POST", "/api/v1/posts",
                Map.of("body", "hi", "gymId", gym.toString(), "audience", "PUBLIC"), alice.accessToken());
        assertThat(privatePublic.statusCode()).isEqualTo(400);
        assertThat(body(privatePublic).get("errors").get(0).get("field").asString()).isEqualTo("audience");
        assertThat(textPost(alice, "default when private", gym).get("audience").asString()).isEqualTo("FOLLOWERS");
    }

    @Test
    void aFollowersOnlyPostOnAPublicProfileStaysWithFollowers() throws Exception {
        TestAccount bob = signUp();
        TestAccount carol = signUp();
        String postId = textPost(alice, "just for my people", gym, "FOLLOWERS").get("id").asString();
        String publicId = textPost(alice, "for everyone", gym, "PUBLIC").get("id").asString();
        follow(carol, alice.username());
        String nearbyTab = "/api/v1/feed?tab=NEARBY&latitude=" + lat + "&longitude=" + lon;
        String profilePosts = "/api/v1/users/" + alice.username() + "/posts";

        assertThat(status(bob, "/api/v1/posts/" + postId)).isEqualTo(404);
        assertThat(status(bob, "/api/v1/posts/" + postId + "/comments")).isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts/" + postId + "/like", null, bob.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts/" + postId + "/comments", Map.of("body", "hey"), bob.accessToken())
                .statusCode()).isEqualTo(404);
        assertThat(postIds(read(bob, nearbyTab))).contains(publicId).doesNotContain(postId);
        assertThat(postIds(read(bob, profilePosts))).contains(publicId).doesNotContain(postId);

        assertThat(status(carol, "/api/v1/posts/" + postId)).isEqualTo(200);
        assertThat(postIds(read(carol, "/api/v1/feed?tab=FOLLOWING"))).contains(postId, publicId);
        assertThat(postIds(read(carol, profilePosts))).contains(postId, publicId);
        assertThat(postIds(read(carol, nearbyTab))).contains(publicId).doesNotContain(postId);

        assertThat(postIds(read(alice, profilePosts))).contains(postId, publicId);
        assertThat(postIds(read(alice, nearbyTab))).doesNotContain(postId);
    }

    @Test
    void likesAreIdempotentAndCountsFollowAfterCommit() throws Exception {
        TestAccount bob = signUp();
        String postId = textPost(alice, "like me", gym).get("id").asString();

        for (int i = 0; i < 2; i++) {
            assertThat(call("POST", "/api/v1/posts/" + postId + "/like", null, bob.accessToken()).statusCode())
                    .isEqualTo(204);
        }
        JsonNode liked = read(bob, "/api/v1/posts/" + postId);
        assertThat(liked.get("likeCount").asInt()).isEqualTo(1);
        assertThat(liked.get("likedByMe").asBoolean()).isTrue();
        assertThat(read(alice, "/api/v1/posts/" + postId).get("likedByMe").asBoolean()).isFalse();

        for (int i = 0; i < 2; i++) {
            assertThat(call("DELETE", "/api/v1/posts/" + postId + "/like", null, bob.accessToken()).statusCode())
                    .isEqualTo(204);
        }
        assertThat(read(bob, "/api/v1/posts/" + postId).get("likeCount").asInt()).isZero();
        assertThat(call("POST", "/api/v1/posts/" + UUID.randomUUID() + "/like", null, bob.accessToken()).statusCode())
                .isEqualTo(404);
    }

    @Test
    void commentsAreOneLevelOldestFirstAndDeletableByTheirAuthorOrThePostsAuthor() throws Exception {
        TestAccount bob = signUp();
        TestAccount carol = signUp();
        String postId = textPost(alice, "comment on me", gym).get("id").asString();
        String bobs = comment(bob, postId, "first").get("id").asString();
        String carols = comment(carol, postId, "second").get("id").asString();
        comment(alice, postId, "third");

        JsonNode page = read(bob, "/api/v1/posts/" + postId + "/comments?limit=2");
        assertThat(page.get("comments").get(0).get("body").asString()).isEqualTo("first");
        assertThat(page.get("comments").get(0).get("canDelete").asBoolean()).isTrue();
        assertThat(page.get("comments").get(1).get("canDelete").asBoolean()).isFalse();
        JsonNode rest = read(bob, "/api/v1/posts/" + postId + "/comments?limit=2&cursor=" + page.get("nextCursor").asString());
        assertThat(rest.get("comments").get(0).get("body").asString()).isEqualTo("third");
        assertThat(rest.hasNonNull("nextCursor")).isFalse();
        assertThat(read(alice, "/api/v1/posts/" + postId).get("commentCount").asInt()).isEqualTo(3);

        assertThat(call("DELETE", "/api/v1/comments/" + carols, null, bob.accessToken()).statusCode())
                .as("bob may not delete carol's comment").isEqualTo(404);
        assertThat(call("DELETE", "/api/v1/comments/" + carols, null, alice.accessToken()).statusCode())
                .as("the post's author may").isEqualTo(204);
        assertThat(call("DELETE", "/api/v1/comments/" + bobs, null, bob.accessToken()).statusCode()).isEqualTo(204);
        assertThat(read(alice, "/api/v1/posts/" + postId).get("commentCount").asInt()).isEqualTo(1);

        assertThat(call("POST", "/api/v1/posts/" + postId + "/comments", Map.of("body", " "), bob.accessToken())
                .statusCode()).isEqualTo(400);
        assertThat(call("POST", "/api/v1/posts/" + postId + "/comments", Map.of("body", "x".repeat(1001)),
                bob.accessToken()).statusCode()).isEqualTo(400);
    }

    @Test
    void userBCannotDeleteUserAsPostAndDeletingAPostRemovesItsLikesAndComments() throws Exception {
        TestAccount bob = signUp();
        String postId = textPost(alice, "mine", gym).get("id").asString();
        call("POST", "/api/v1/posts/" + postId + "/like", null, bob.accessToken());
        comment(bob, postId, "hello");

        assertThat(call("DELETE", "/api/v1/posts/" + postId, null, bob.accessToken()).statusCode()).isEqualTo(404);
        assertThat(status(bob, "/api/v1/posts/" + postId)).isEqualTo(200);

        assertThat(call("DELETE", "/api/v1/posts/" + postId, null, alice.accessToken()).statusCode()).isEqualTo(204);

        UUID id = UUID.fromString(postId);
        assertThat(jdbc.sql("SELECT count(*) FROM likes WHERE post_id = :p").param("p", id).query(Integer.class)
                .single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM comments WHERE post_id = :p").param("p", id).query(Integer.class)
                .single()).isZero();
        assertThat(call("DELETE", "/api/v1/posts/" + postId, null, alice.accessToken()).statusCode()).isEqualTo(404);
    }

    @Test
    void aFollowersOnlyAuthorsPostsStayWithTheirFollowers() throws Exception {
        TestAccount bob = signUp();
        TestAccount carol = signUp();
        setVisibility(alice, "FOLLOWERS");
        String postId = textPost(alice, "followers only", gym).get("id").asString();
        follow(carol, alice.username());
        call("POST", "/api/v1/users/me/follow-requests/" + carol.username() + "/accept", null, alice.accessToken());

        assertThat(status(bob, "/api/v1/posts/" + postId)).isEqualTo(404);
        assertThat(status(bob, "/api/v1/posts/" + postId + "/comments")).isEqualTo(404);
        assertThat(call("POST", "/api/v1/posts/" + postId + "/like", null, bob.accessToken()).statusCode()).isEqualTo(404);
        assertThat(postIds(read(bob, "/api/v1/feed?tab=NEARBY&latitude=" + lat + "&longitude=" + lon)))
                .doesNotContain(postId);

        assertThat(status(carol, "/api/v1/posts/" + postId)).isEqualTo(200);
        assertThat(postIds(read(carol, "/api/v1/feed?tab=FOLLOWING"))).contains(postId);
    }

    @Test
    void suggestionsAreLiftersAtMyGymsMostLiftsFirst() throws Exception {
        UUID busy = fixtureUser(true);
        UUID quiet = fixtureUser(true);
        UUID privateLifter = fixtureUser(false);
        UUID hidden = Fixtures.user(jdbc, com.liftboard.users.domain.Division.OPEN, false, false);
        UUID followed = fixtureUser(true);
        UUID elsewhere = fixtureUser(true);
        UUID otherGym = Fixtures.gym(jdbc, "Other " + UUID.randomUUID());
        for (UUID lifter : List.of(busy, busy, busy, quiet, privateLifter, hidden, followed)) {
            Fixtures.lift(jdbc, lifter, gym, com.liftboard.lifts.domain.LiftType.SQUAT, "100", 1, "80", 30,
                    com.liftboard.users.domain.Division.OPEN, com.liftboard.lifts.domain.VerificationStatus.UNVERIFIED,
                    Instant.now().minus(2, ChronoUnit.DAYS));
        }
        Fixtures.lift(jdbc, elsewhere, otherGym, com.liftboard.lifts.domain.LiftType.SQUAT, "100", 1, "80", 30,
                com.liftboard.users.domain.Division.OPEN, com.liftboard.lifts.domain.VerificationStatus.UNVERIFIED,
                Instant.now().minus(2, ChronoUnit.DAYS));
        Fixtures.follow(jdbc, alice.id(), followed, true);

        assertThat(read(alice, "/api/v1/users/suggestions").get("suggestions").size()).as("no lifts yet").isZero();
        logLift(alice, gym, "SQUAT", "90", 1);

        JsonNode suggestions = read(alice, "/api/v1/users/suggestions").get("suggestions");
        List<String> names = new ArrayList<>();
        suggestions.forEach(s -> names.add(s.get("lifter").get("username").asString()));
        assertThat(names).containsExactly(Fixtures.username(jdbc, busy), Fixtures.username(jdbc, quiet));
        assertThat(suggestions.get(0).get("liftsAtYourGyms").asInt()).isEqualTo(3);
    }

    @Test
    void deletingAnAccountRemovesItsFeedAndSocialDataAndFixesOtherPeoplesCounts() throws Exception {
        TestAccount bob = signUp();
        String alicesPost = textPost(alice, "alice's", gym).get("id").asString();
        String bobsPost = textPost(bob, "bob's", gym).get("id").asString();
        call("POST", "/api/v1/posts/" + alicesPost + "/like", null, bob.accessToken());
        comment(bob, alicesPost, "from bob");
        call("POST", "/api/v1/posts/" + bobsPost + "/like", null, alice.accessToken());
        follow(bob, alice.username());
        follow(alice, bob.username());

        JsonNode export = read(bob, "/api/v1/users/me/export").get("other");
        assertThat(export.get("feed").get("posts").size()).isEqualTo(1);
        assertThat(export.get("feed").get("comments").size()).isEqualTo(1);
        assertThat(export.get("feed").get("likes").size()).isEqualTo(1);
        assertThat(export.get("social").get("following").get(0).get("username").asString()).isEqualTo(alice.username());
        assertThat(export.get("social").get("followers").size()).isEqualTo(1);

        assertThat(call("DELETE", "/api/v1/users/me", null, bob.accessToken()).statusCode()).isEqualTo(204);

        JsonNode post = read(alice, "/api/v1/posts/" + alicesPost);
        assertThat(post.get("likeCount").asInt()).isZero();
        assertThat(post.get("commentCount").asInt()).isZero();
        assertThat(read(alice, "/api/v1/users/me").get("followersCount").asInt()).isZero();
        assertThat(read(alice, "/api/v1/users/me").get("followingCount").asInt()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM posts WHERE user_id = :u").param("u", bob.id()).query(Integer.class)
                .single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM likes WHERE post_id = :p").param("p", UUID.fromString(bobsPost))
                .query(Integer.class).single()).isZero();
    }

    private JsonNode comment(TestAccount who, String postId, String text) throws Exception {
        HttpResponse<String> response = call("POST", "/api/v1/posts/" + postId + "/comments", Map.of("body", text),
                who.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response);
    }

    private String uploadPhoto(TestAccount account, byte[] bytes) throws Exception {
        HttpResponse<String> created = call("POST", "/api/v1/media/uploads",
                Map.of("purpose", "POST_PHOTO", "contentType", "image/jpeg", "sizeBytes", bytes.length),
                account.accessToken());
        assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
        JsonNode ticket = body(created);
        HttpResponse<String> put = send(HttpRequest.newBuilder(uri(ticket.get("url").asString()))
                .header("Content-Type", "image/jpeg")
                .PUT(HttpRequest.BodyPublishers.ofByteArray(bytes)));
        assertThat(put.statusCode()).isEqualTo(200);
        return ticket.get("uploadId").asString();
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
