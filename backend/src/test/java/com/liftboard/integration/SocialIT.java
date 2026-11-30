package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.users.repository.SocialQueries;
import java.net.http.HttpResponse;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Following, requests, friends, the daily limits, counts, people lists and search, end to end
 * (docs/PLAN.md section 14).
 */
class SocialIT extends SocialTestSupport {

    @Autowired
    private SocialQueries social;

    @Test
    void followingAPublicProfileIsImmediateAndFollowingBackMakesFriends() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();

        JsonNode relationship = follow(alice, bob.username());

        assertThat(relationship.get("following").asString()).isEqualTo("ACCEPTED");
        assertThat(relationship.get("friends").asBoolean()).isFalse();
        assertThat(follow(alice, bob.username()).get("following").asString()).as("following twice changes nothing")
                .isEqualTo("ACCEPTED");
        JsonNode bobsProfile = read(alice, "/api/v1/users/" + bob.username());
        assertThat(bobsProfile.get("followersCount").asInt()).isEqualTo(1);
        assertThat(bobsProfile.get("relationship").get("following").asString()).isEqualTo("ACCEPTED");

        JsonNode back = follow(bob, alice.username());

        assertThat(back.get("friends").asBoolean()).isTrue();
        assertThat(read(alice, "/api/v1/users/" + bob.username() + "/relationship").get("friends").asBoolean()).isTrue();
        assertThat(read(alice, "/api/v1/users/me").get("friendsCount").asInt()).isEqualTo(1);
        assertThat(read(bob, "/api/v1/users/me").get("friendsCount").asInt()).isEqualTo(1);
        assertThat(usernames(read(alice, "/api/v1/users/me/friends"))).containsExactly(bob.username());
    }

    @Test
    void followingAFollowersOnlyProfileSendsARequestThatTheOwnerAccepts() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        setVisibility(bob, "FOLLOWERS");

        assertThat(follow(alice, bob.username()).get("following").asString()).isEqualTo("REQUESTED");

        assertThat(read(alice, "/api/v1/users/" + bob.username()).get("isPrivate").asBoolean()).isTrue();
        assertThat(status(alice, "/api/v1/users/" + bob.username() + "/lifts")).isEqualTo(403);
        assertThat(status(alice, "/api/v1/users/" + bob.username() + "/posts")).isEqualTo(403);
        assertThat(read(bob, "/api/v1/users/me").get("pendingFollowRequests").asInt()).isEqualTo(1);
        assertThat(usernames(read(bob, "/api/v1/users/me/follow-requests"))).containsExactly(alice.username());

        HttpResponse<String> accepted = call("POST", "/api/v1/users/me/follow-requests/" + alice.username() + "/accept",
                null, bob.accessToken());

        assertThat(accepted.statusCode()).isEqualTo(204);
        assertThat(read(alice, "/api/v1/users/" + bob.username() + "/relationship").get("following").asString())
                .isEqualTo("ACCEPTED");
        assertThat(read(alice, "/api/v1/users/" + bob.username()).get("isPrivate").asBoolean()).isFalse();
        assertThat(status(alice, "/api/v1/users/" + bob.username() + "/lifts")).isEqualTo(200);
        assertThat(status(alice, "/api/v1/users/" + bob.username() + "/posts")).isEqualTo(200);
        assertThat(read(bob, "/api/v1/users/me").get("followersCount").asInt()).isEqualTo(1);
        assertThat(read(bob, "/api/v1/users/me").get("pendingFollowRequests").asInt()).isZero();
        assertThat(call("POST", "/api/v1/users/me/follow-requests/" + alice.username() + "/accept", null,
                bob.accessToken()).statusCode()).as("nothing left to accept").isEqualTo(404);
    }

    @Test
    void aDeclinedRequestCannotBeSentAgainFor30Days() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        setVisibility(bob, "FOLLOWERS");
        follow(alice, bob.username());

        assertThat(call("POST", "/api/v1/users/me/follow-requests/" + alice.username() + "/decline", null,
                bob.accessToken()).statusCode()).isEqualTo(204);

        assertThat(read(alice, "/api/v1/users/" + bob.username() + "/relationship").get("following").asString())
                .isEqualTo("NONE");
        HttpResponse<String> again = call("POST", "/api/v1/users/" + bob.username() + "/follow", null,
                alice.accessToken());
        assertThat(again.statusCode()).isEqualTo(409);
        assertThat(body(again).get("code").asString()).isEqualTo("CONFLICT");

        jdbc.sql("UPDATE follow_declines SET declined_at = now() - interval '31 days' WHERE follower_id = :a")
                .param("a", alice.id()).update();
        assertThat(follow(alice, bob.username()).get("following").asString()).isEqualTo("REQUESTED");
    }

    @Test
    void requestsCanBeWithdrawnAndFollowersRemovedWithoutTellingAnyone() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        TestAccount carol = signUp();
        setVisibility(bob, "FOLLOWERS");
        follow(alice, bob.username());

        HttpResponse<String> withdrawn = call("DELETE", "/api/v1/users/" + bob.username() + "/follow", null,
                alice.accessToken());

        assertThat(withdrawn.statusCode()).isEqualTo(200);
        assertThat(body(withdrawn).get("following").asString()).isEqualTo("NONE");
        assertThat(read(bob, "/api/v1/users/me").get("pendingFollowRequests").asInt()).isZero();

        setVisibility(bob, "PUBLIC");
        follow(carol, bob.username());
        assertThat(call("DELETE", "/api/v1/users/me/followers/" + carol.username(), null, bob.accessToken())
                .statusCode()).isEqualTo(204);

        assertThat(read(carol, "/api/v1/users/" + bob.username() + "/relationship").get("following").asString())
                .isEqualTo("NONE");
        assertThat(read(bob, "/api/v1/users/me").get("followersCount").asInt()).isZero();
        assertThat(read(carol, "/api/v1/users/me").get("followingCount").asInt()).isZero();
        assertThat(emails.countTo(carol.email())).as("only the signup code").isEqualTo(1);
    }

    @Test
    void makingAProfilePublicAcceptsTheWaitingRequests() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        setVisibility(bob, "FOLLOWERS");
        follow(alice, bob.username());

        setVisibility(bob, "PUBLIC");

        assertThat(read(alice, "/api/v1/users/" + bob.username() + "/relationship").get("following").asString())
                .isEqualTo("ACCEPTED");
        assertThat(read(bob, "/api/v1/users/me").get("followersCount").asInt()).isEqualTo(1);
    }

    @Test
    void nobodyFollowsThemselvesOrStrangersWhoDoNotExist() throws Exception {
        TestAccount alice = signUp();

        HttpResponse<String> self = call("POST", "/api/v1/users/" + alice.username() + "/follow", null,
                alice.accessToken());
        assertThat(self.statusCode()).isEqualTo(400);
        assertThat(body(self).get("errors").get(0).get("field").asString()).isEqualTo("username");
        assertThat(call("POST", "/api/v1/users/nobody_here_xyz/follow", null, alice.accessToken()).statusCode())
                .isEqualTo(404);
        assertThat(read(alice, "/api/v1/users/" + alice.username() + "/relationship").get("following").asString())
                .isEqualTo("NONE");
        assertThat(call("POST", "/api/v1/users/" + alice.username() + "/block", null, alice.accessToken())
                .statusCode()).isEqualTo(400);
    }

    @Test
    void theDailyFollowAndRequestLimitsHold() throws Exception {
        TestAccount alice = signUp();
        // application-test.yml: 25 follows a day, of which 3 requests.
        for (int i = 0; i < 25; i++) {
            follow(alice, Fixtures.username(jdbc, fixtureUser(true)));
        }
        HttpResponse<String> tooMany = call("POST", "/api/v1/users/" + Fixtures.username(jdbc, fixtureUser(true))
                + "/follow", null, alice.accessToken());
        assertThat(tooMany.statusCode()).isEqualTo(429);
        assertThat(tooMany.headers().firstValue("Retry-After")).isPresent();

        TestAccount dave = signUp();
        for (int i = 0; i < 3; i++) {
            assertThat(follow(dave, Fixtures.username(jdbc, fixtureUser(false))).get("following").asString())
                    .isEqualTo("REQUESTED");
        }
        assertThat(call("POST", "/api/v1/users/" + Fixtures.username(jdbc, fixtureUser(false)) + "/follow", null,
                dave.accessToken()).statusCode()).isEqualTo(429);
        assertThat(follow(dave, Fixtures.username(jdbc, fixtureUser(true))).get("following").asString())
                .as("public follows still have room").isEqualTo("ACCEPTED");
    }

    @Test
    void countsMatchTheFollowsTableAfterABurstOfFollowsAndUnfollows() throws Exception {
        TestAccount alice = signUp();
        List<UUID> others = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            others.add(fixtureUser(true));
        }
        for (UUID other : others) {
            follow(alice, Fixtures.username(jdbc, other));
        }
        for (UUID other : others.subList(0, 3)) {
            call("DELETE", "/api/v1/users/" + Fixtures.username(jdbc, other) + "/follow", null, alice.accessToken());
        }
        follow(alice, Fixtures.username(jdbc, others.getFirst()));
        Fixtures.follow(jdbc, others.get(5), alice.id(), true);
        // The fixture follow above skipped the outbox; one more real change recounts alice.
        call("DELETE", "/api/v1/users/" + Fixtures.username(jdbc, others.get(3)) + "/follow", null, alice.accessToken());

        int[] counts = storedCounts(alice.id());
        int following = jdbc.sql("SELECT count(*) FROM follows WHERE follower_id = :a AND status = 'ACCEPTED'")
                .param("a", alice.id()).query(Integer.class).single();
        assertThat(counts[1]).isEqualTo(following).isEqualTo(5);
        assertThat(counts[0]).isEqualTo(1);
        assertThat(counts[2]).as("others.get(5) follows back").isEqualTo(1);
        assertThat(storedCounts(others.getFirst())[0]).isEqualTo(1);
        assertThat(storedCounts(others.get(2))[0]).isZero();

        // The nightly repair finds the fixture follow's followee drifted, and nothing else of alice's.
        social.recountAll();
        assertThat(storedCounts(others.get(5))[1]).isEqualTo(1);
        assertThat(storedCounts(alice.id())).containsExactly(counts);
    }

    @Test
    void followerListsPageThroughWithoutGapsAndRespectPrivacy() throws Exception {
        TestAccount bob = signUp();
        TestAccount viewer = signUp();
        List<String> expected = new ArrayList<>();
        for (int i = 0; i < 23; i++) {
            UUID follower = fixtureUser(true);
            Fixtures.follow(jdbc, follower, bob.id(), true);
            expected.add(Fixtures.username(jdbc, follower));
        }

        List<String> seen = new ArrayList<>();
        String cursor = null;
        int pages = 0;
        do {
            JsonNode page = read(viewer, "/api/v1/users/" + bob.username() + "/followers?limit=10"
                    + (cursor == null ? "" : "&cursor=" + cursor));
            seen.addAll(usernames(page));
            cursor = page.hasNonNull("nextCursor") ? page.get("nextCursor").asString() : null;
            pages++;
        } while (cursor != null);

        assertThat(pages).isEqualTo(3);
        assertThat(seen).hasSize(23).doesNotHaveDuplicates().containsExactlyInAnyOrderElementsOf(expected);
        assertThat(status(viewer, "/api/v1/users/" + bob.username() + "/followers?cursor=garbage")).isEqualTo(400);
        assertThat(status(viewer, "/api/v1/users/" + bob.username() + "/followers?limit=51")).isEqualTo(400);
        String followingCursor = read(viewer, "/api/v1/users/" + bob.username() + "/followers?limit=1")
                .get("nextCursor").asString();
        assertThat(status(viewer, "/api/v1/users/" + bob.username() + "/following?cursor=" + followingCursor))
                .as("a cursor from another list").isEqualTo(400);

        setVisibility(bob, "FOLLOWERS");
        assertThat(status(viewer, "/api/v1/users/" + bob.username() + "/followers")).isEqualTo(403);
        assertThat(status(viewer, "/api/v1/users/" + bob.username() + "/following")).isEqualTo(403);
        assertThat(status(bob, "/api/v1/users/" + bob.username() + "/followers")).isEqualTo(200);
    }

    @Test
    void searchFindsPartialNamesOfPublicProfilesAndOfPeopleAlreadyFollowed() throws Exception {
        TestAccount alice = signUp();
        String tag = "zq" + UUID.randomUUID().toString().substring(0, 6);
        UUID publicOne = Fixtures.user(jdbc, com.liftboard.users.domain.Division.OPEN, true, false);
        UUID privateOne = fixtureUser(false);
        UUID privateFollowed = fixtureUser(false);
        rename(publicOne, "a_" + tag + "_pub");
        rename(privateOne, "b_" + tag + "_priv");
        rename(privateFollowed, "c_" + tag + "_fol");
        Fixtures.follow(jdbc, alice.id(), privateFollowed, true);

        JsonNode found = read(alice, "/api/v1/users/search?q=" + tag.toUpperCase());

        assertThat(usernames(found)).containsExactlyInAnyOrder("a_" + tag + "_pub", "c_" + tag + "_fol");
        assertThat(usernames(read(alice, "/api/v1/users/search?q=a_" + tag))).first()
                .as("prefix matches first").isEqualTo("a_" + tag + "_pub");
        assertThat(usernames(read(alice, "/api/v1/users/search?q=" + alice.username()))).as("never yourself")
                .doesNotContain(alice.username());
        assertThat(usernames(read(alice, "/api/v1/users/search?q=%25%25"))).as("% is a character, not a wildcard")
                .isEmpty();
        assertThat(status(alice, "/api/v1/users/search?q=a")).isEqualTo(400);
        assertThat(status(alice, "/api/v1/users/search?q=" + "x".repeat(31))).isEqualTo(400);
    }

    @Test
    void searchAndSuggestionsAreNotUsernamesThatShadowProfiles() throws Exception {
        TestAccount alice = signUp();
        for (String reserved : List.of("search", "suggestions")) {
            HttpResponse<String> check = call("GET", "/api/v1/auth/username-availability?username=" + reserved, null,
                    null);
            assertThat(body(check).get("available").asBoolean()).as(reserved).isFalse();
        }
        assertThat(new HashSet<>(List.of(status(alice, "/api/v1/users/suggestions"),
                status(alice, "/api/v1/users/search?q=ab")))).containsOnly(200);
    }

    private void rename(UUID userId, String username) {
        jdbc.sql("UPDATE users SET username = :n WHERE id = :id").param("n", username).param("id", userId).update();
    }
}
