package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.notifications.domain.PushMessages.PushMessage;
import com.liftboard.notifications.service.LoggingPushSender;
import com.liftboard.notifications.service.PushDispatcher;
import com.liftboard.notifications.service.PushSender;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * In-app notifications, push settings and devices, and push batching with the daily cap
 * (docs/PLAN.md sections 5.3 and 14.7, docs/adr/0017).
 */
class NotificationIT extends ModerationTestSupport {

    @Autowired
    private PushDispatcher dispatcher;

    @Autowired
    private PushSender pushSender;

    @Test
    void likesAndCommentsNotifyTheAuthorAndAnUnlikeTakesItBack() throws Exception {
        TestAccount author = signUp();
        TestAccount fan = signUp();
        follow(fan, author.username());
        String post = textPost(author, "notify me " + UUID.randomUUID(), null).get("id").asString();

        assertThat(call("POST", "/api/v1/posts/" + post + "/like", null, fan.accessToken()).statusCode()).isEqualTo(204);
        JsonNode like = only(author, "LIKE");
        assertThat(like.get("actor").get("username").asString()).isEqualTo(fan.username());
        assertThat(like.get("postId").asString()).isEqualTo(post);
        assertThat(like.get("read").asBoolean()).isFalse();

        assertThat(call("DELETE", "/api/v1/posts/" + post + "/like", null, fan.accessToken()).statusCode())
                .isEqualTo(204);
        assertThat(types(author)).doesNotContain("LIKE");

        call("POST", "/api/v1/posts/" + post + "/comments", Map.of("body", "great lift"), fan.accessToken());
        JsonNode comment = only(author, "COMMENT");
        assertThat(comment.get("commentPreview").asString()).isEqualTo("great lift");
        // Your own likes and comments tell you nothing.
        call("POST", "/api/v1/posts/" + post + "/like", null, author.accessToken());
        call("POST", "/api/v1/posts/" + post + "/comments", Map.of("body", "thanks"), author.accessToken());
        assertThat(types(author)).containsExactlyInAnyOrder("COMMENT", "NEW_FOLLOWER");
    }

    @Test
    void followsAndRequestsNotifyAndAcceptingTellsTheRequester() throws Exception {
        TestAccount publicPerson = signUp();
        TestAccount privatePerson = signUp();
        TestAccount fan = signUp();
        setVisibility(privatePerson, "FOLLOWERS");

        follow(fan, publicPerson.username());
        assertThat(only(publicPerson, "NEW_FOLLOWER").get("actor").get("username").asString()).isEqualTo(fan.username());
        call("DELETE", "/api/v1/users/" + publicPerson.username() + "/follow", null, fan.accessToken());
        assertThat(types(publicPerson)).isEmpty();

        follow(fan, privatePerson.username());
        assertThat(types(privatePerson)).containsExactly("FOLLOW_REQUEST");
        assertThat(call("POST", "/api/v1/users/me/follow-requests/" + fan.username() + "/accept", null,
                privatePerson.accessToken()).statusCode()).isEqualTo(204);
        assertThat(types(privatePerson)).isEmpty();
        assertThat(only(fan, "FOLLOW_ACCEPTED").get("actor").get("username").asString())
                .isEqualTo(privatePerson.username());
    }

    @Test
    void beatingSomeoneOnAGymBoardTellsThemOnce() throws Exception {
        TestAccount leader = signUp();
        TestAccount challenger = signUp();
        TestAccount hidden = signUp();
        call("PATCH", "/api/v1/users/me", Map.of("showOnLeaderboards", false), hidden.accessToken());
        UUID gym = Fixtures.gym(jdbc, "Pass Gym " + UUID.randomUUID());
        logLift(leader, gym, "SQUAT", "180", 1);
        logLift(hidden, gym, "SQUAT", "170", 1);
        logLift(challenger, gym, "SQUAT", "150", 1);
        assertThat(types(leader)).isEmpty();

        logLift(challenger, gym, "SQUAT", "185", 1);
        JsonNode passed = only(leader, "PASSED_ON_BOARD");
        assertThat(passed.get("actor").get("username").asString()).isEqualTo(challenger.username());
        assertThat(passed.get("gymId").asString()).isEqualTo(gym.toString());
        assertThat(passed.get("liftType").asString()).isEqualTo("SQUAT");
        // Someone hidden from boards was never on the board, so was not passed.
        assertThat(types(hidden)).isEmpty();

        // A smaller lift than the challenger's best passes nobody.
        logLift(challenger, gym, "SQUAT", "160", 1);
        assertThat(types(leader)).containsExactly("PASSED_ON_BOARD");
    }

    @Test
    void notificationsFromSomeoneBlockedDisappear() throws Exception {
        TestAccount author = signUp();
        TestAccount fan = signUp();
        follow(fan, author.username());
        assertThat(types(author)).containsExactly("NEW_FOLLOWER");
        block(author, fan.username());
        assertThat(types(author)).isEmpty();
        assertThat(read(author, "/api/v1/notifications/unread-count").get("count").asLong()).isZero();
    }

    @Test
    void readingMarksEverythingRead() throws Exception {
        TestAccount author = signUp();
        follow(signUp(), author.username());
        follow(signUp(), author.username());
        assertThat(read(author, "/api/v1/notifications/unread-count").get("count").asLong()).isEqualTo(2);
        assertThat(read(author, "/api/v1/notifications").get("unreadCount").asLong()).isEqualTo(2);
        assertThat(call("POST", "/api/v1/notifications/read", null, author.accessToken()).statusCode()).isEqualTo(204);
        assertThat(read(author, "/api/v1/notifications/unread-count").get("count").asLong()).isZero();
        assertThat(read(author, "/api/v1/notifications").get("items").findValuesAsString("read"))
                .allMatch("true"::equals);
    }

    @Test
    void theInboxPagesWithACursor() throws Exception {
        TestAccount author = signUp();
        for (int i = 0; i < 3; i++) {
            follow(signUp(), author.username());
        }
        JsonNode first = read(author, "/api/v1/notifications?limit=2");
        assertThat(first.get("items").size()).isEqualTo(2);
        JsonNode second = read(author, "/api/v1/notifications?limit=2&cursor=" + first.get("nextCursor").asString());
        assertThat(second.get("items").size()).isEqualTo(1);
        assertThat(second.get("nextCursor").isNull()).isTrue();
        assertThat(status(author, "/api/v1/notifications?cursor=nonsense")).isEqualTo(400);
        assertThat(status(author, "/api/v1/notifications?limit=500")).isEqualTo(400);
    }

    @Test
    void pushSwitchesCoverEveryTypeButModerationNotices() throws Exception {
        TestAccount user = signUp();
        JsonNode settings = read(user, "/api/v1/notifications/settings").get("settings");
        assertThat(settings.findValuesAsString("type")).hasSize(7).contains("ACHIEVEMENT")
                .doesNotContain("CONTENT_REMOVED");
        HttpResponse<String> changed = call("PUT", "/api/v1/notifications/settings",
                Map.of("settings", List.of(Map.of("type", "LIKE", "push", false))), user.accessToken());
        assertThat(changed.statusCode()).isEqualTo(200);
        assertThat(pushFor(body(changed), "LIKE")).isFalse();
        assertThat(pushFor(body(changed), "COMMENT")).isTrue();
        assertThat(call("PUT", "/api/v1/notifications/settings",
                Map.of("settings", List.of(Map.of("type", "CONTENT_REMOVED", "push", false))), user.accessToken())
                .statusCode()).isEqualTo(400);
    }

    @Test
    void devicesNeedAnExpoTokenAndOnlyTheOwnerCanRemoveOne() throws Exception {
        TestAccount alice = signUp();
        TestAccount bob = signUp();
        String token = token();
        assertThat(registerDevice(alice, "not-a-token")).isEqualTo(400);
        assertThat(registerDevice(alice, token)).isEqualTo(204);
        assertThat(registerDevice(alice, token)).isEqualTo(204);
        call("DELETE", "/api/v1/notifications/devices?token=" + encode(token), null, bob.accessToken());
        assertThat(deviceOwner(token)).isEqualTo(alice.id());
        // A token registered by someone else (a shared phone) moves to them.
        assertThat(registerDevice(bob, token)).isEqualTo(204);
        assertThat(deviceOwner(token)).isEqualTo(bob.id());
        call("DELETE", "/api/v1/notifications/devices?token=" + encode(token), null, bob.accessToken());
        assertThat(jdbc.sql("SELECT count(*) FROM push_tokens WHERE token = :t").param("t", token)
                .query(Integer.class).single()).isZero();
    }

    @Test
    void waitingNotificationsGoOutAsOneGroupedPush() throws Exception {
        TestAccount author = signUp();
        String token = token();
        registerDevice(author, token);
        String post = textPost(author, "push me " + UUID.randomUUID(), null).get("id").asString();
        jdbc.sql("UPDATE users SET profile_visibility = 'PUBLIC' WHERE id = :id").param("id", author.id()).update();
        for (int i = 0; i < 3; i++) {
            TestAccount fan = signUp();
            follow(fan, author.username());
            call("POST", "/api/v1/posts/" + post + "/like", null, fan.accessToken());
        }
        dispatcher.runOnce();
        List<PushMessage> pushes = logged().sentTo(token);
        assertThat(pushes).hasSize(1);
        // 3 follows, 3 likes, and the Hello, Gym badge for the author's first post.
        assertThat(pushes.getFirst().count()).isEqualTo(7);
        assertThat(pushStatuses(author)).containsOnly("SENT");
        dispatcher.runOnce();
        assertThat(logged().sentTo(token)).hasSize(1);
    }

    @Test
    void switchedOffTypesAndPeopleWithoutDevicesGetNoPush() throws Exception {
        TestAccount quiet = signUp();
        TestAccount noDevice = signUp();
        String token = token();
        registerDevice(quiet, token);
        call("PUT", "/api/v1/notifications/settings",
                Map.of("settings", List.of(Map.of("type", "NEW_FOLLOWER", "push", false))), quiet.accessToken());
        follow(signUp(), quiet.username());
        follow(signUp(), noDevice.username());
        dispatcher.runOnce();
        assertThat(logged().sentTo(token)).isEmpty();
        assertThat(pushStatuses(quiet)).containsOnly("SKIPPED");
        assertThat(pushStatuses(noDevice)).containsOnly("SKIPPED");
        // Still in the in-app list.
        assertThat(types(quiet)).containsExactly("NEW_FOLLOWER");
    }

    @Test
    void nobodyGetsMoreThanFivePushesADay() throws Exception {
        TestAccount popular = signUp();
        String token = token();
        registerDevice(popular, token);
        for (int i = 0; i < 7; i++) {
            follow(signUp(), popular.username());
            dispatcher.runOnce();
        }
        assertThat(logged().sentTo(token)).hasSize(5);
        assertThat(pushStatuses(popular)).containsExactlyInAnyOrder("SENT", "SENT", "SENT", "SENT", "SENT", "SKIPPED",
                "SKIPPED");
        assertThat(types(popular)).hasSize(7);
    }

    @Test
    void deletingTheAccountRemovesItsNotificationsAndDevices() throws Exception {
        TestAccount user = signUp();
        registerDevice(user, token());
        follow(signUp(), user.username());
        JsonNode export = read(user, "/api/v1/users/me/export").get("other");
        assertThat(export.get("notifications").get("notifications").size()).isEqualTo(1);
        assertThat(export.get("notifications").get("pushDevices").size()).isEqualTo(1);
        assertThat(export.get("notifications").toString()).doesNotContain("ExponentPushToken");
        assertThat(export.has("reports")).isTrue();

        assertThat(call("DELETE", "/api/v1/users/me", null, user.accessToken()).statusCode()).isEqualTo(204);
        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = :id").param("id", user.id())
                .query(Integer.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM push_tokens WHERE user_id = :id").param("id", user.id())
                .query(Integer.class).single()).isZero();
    }

    // ---- helpers --------------------------------------------------------------------------------

    /** The types in someone's inbox, leaving out badge unlocks, which ProgressIT covers. */
    private List<String> types(TestAccount who) throws Exception {
        return read(who, "/api/v1/notifications").get("items").findValuesAsString("type").stream()
                .filter(type -> !type.equals("ACHIEVEMENT"))
                .toList();
    }

    private JsonNode only(TestAccount who, String type) throws Exception {
        JsonNode items = read(who, "/api/v1/notifications").get("items");
        JsonNode found = null;
        for (JsonNode item : items) {
            if (item.get("type").asString().equals(type)) {
                assertThat(found).as("only one " + type).isNull();
                found = item;
            }
        }
        assertThat(found).as(type).isNotNull();
        return found;
    }

    private static boolean pushFor(JsonNode settings, String type) {
        for (JsonNode s : settings.get("settings")) {
            if (s.get("type").asString().equals(type)) {
                return s.get("push").asBoolean();
            }
        }
        throw new AssertionError("no setting for " + type);
    }

    private int registerDevice(TestAccount who, String token) throws Exception {
        return call("POST", "/api/v1/notifications/devices", Map.of("token", token, "platform", "ANDROID"),
                who.accessToken()).statusCode();
    }

    private UUID deviceOwner(String token) {
        return jdbc.sql("SELECT user_id FROM push_tokens WHERE token = :t").param("t", token).query(UUID.class).single();
    }

    private List<String> pushStatuses(TestAccount who) {
        return jdbc.sql("SELECT push_status FROM notifications WHERE recipient_id = :id").param("id", who.id())
                .query(String.class).list();
    }

    private LoggingPushSender logged() {
        return (LoggingPushSender) pushSender;
    }

    private static String token() {
        return "ExponentPushToken[" + UUID.randomUUID().toString().replace("-", "") + "]";
    }

    private static String encode(String value) {
        return java.net.URLEncoder.encode(value, java.nio.charset.StandardCharsets.UTF_8);
    }
}
