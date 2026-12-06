package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.lifts.service.LiftModeration;
import com.liftboard.progress.service.ProgressEngine;
import com.liftboard.progress.service.ProgressEngine.Check;
import com.liftboard.users.domain.Division;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

/**
 * Levels, XP and achievements end to end (docs/PLAN.md section 18, docs/adr/0021): what logging,
 * passing, deleting and a moderator's removal pay or take back, the showcase rules, privacy, the time
 * zone, notifications and the backfill.
 */
class ProgressIT extends SocialTestSupport {

    @Autowired
    private ProgressEngine engine;

    @Autowired
    private LiftModeration liftModeration;

    private JsonNode progress(TestAccount who) throws Exception {
        return read(who, "/api/v1/users/me/progress");
    }

    private static List<String> keys(JsonNode achievements) {
        List<String> keys = new ArrayList<>();
        achievements.forEach(a -> keys.add(a.get("key").asString()));
        return keys;
    }

    /** A JSON field that is missing or null. */
    private static boolean absent(JsonNode node) {
        return node == null || node.isNull();
    }

    private long liveXp(UUID userId, String source) {
        return jdbc.sql("""
                SELECT COALESCE(sum(amount), 0) FROM xp_events
                WHERE user_id = :u AND source = :s AND reversed_at IS NULL
                """)
                .param("u", userId).param("s", source).query(Long.class).single();
    }

    private List<String> earnedKeys(UUID userId) {
        return jdbc.sql("SELECT achievement_key FROM user_achievements WHERE user_id = :u")
                .param("u", userId).query(String.class).list();
    }

    @Test
    void aFirstLiftPaysXpUnlocksBadgesAndIsCelebratedOnce() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());

        logLift(lifter, gym, "SQUAT", "50", 5);

        JsonNode mine = progress(lifter);
        // 20 for the lift, 25 for the first of the day; alone on the board, so first place and the
        // podium, but no first-place XP, because nobody was passed.
        assertThat(liveXp(lifter.id(), "LIFT")).isEqualTo(20);
        assertThat(liveXp(lifter.id(), "FIRST_OF_DAY")).isEqualTo(25);
        assertThat(liveXp(lifter.id(), "TOOK_FIRST")).isZero();
        // Early Bird, Night Owl or New Year can come too, depending on when the test runs (UTC).
        List<String> unseen = keys(mine.get("unseen"));
        assertThat(unseen).contains("first_rep", "number_one", "podium");
        assertThat(unseen).allMatch(k -> List.of("first_rep", "number_one", "podium", "early_bird", "night_owl",
                "new_year").contains(k));
        long badgeXp = 0;
        for (JsonNode a : mine.get("unseen")) {
            badgeXp += a.get("xp").asLong();
        }
        assertThat(badgeXp).isGreaterThanOrEqualTo(100 + 750 + 300);
        long expected = 20 + 25 + badgeXp;
        assertThat(mine.get("level").get("totalXp").asLong()).isEqualTo(expected);
        assertThat(mine.get("level").get("level").asInt()).isGreaterThan(1);
        assertThat(mine.get("levelUpFrom").asInt()).isEqualTo(1);

        JsonNode inbox = read(lifter, "/api/v1/notifications");
        List<String> badgeNames = new ArrayList<>();
        inbox.get("items").forEach(n -> {
            if (n.get("type").asString().equals("ACHIEVEMENT")) {
                badgeNames.add(n.get("achievementName").asString());
            }
        });
        assertThat(badgeNames).contains("First Rep", "Number One", "Podium").hasSize(unseen.size());

        assertThat(call("POST", "/api/v1/users/me/progress/seen", null, lifter.accessToken()).statusCode())
                .isEqualTo(204);
        JsonNode after = progress(lifter);
        assertThat(after.get("unseen")).isEmpty();
        assertThat(absent(after.get("levelUpFrom"))).isTrue();
    }

    @Test
    void passingSomeoneForFirstPlacePaysAndMovesTheFirstPlace() throws Exception {
        TestAccount holder = signUp();
        TestAccount challenger = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(holder, gym, "BENCH", "80", 3);
        assertThat(jdbc.sql("SELECT count(*) FROM first_places WHERE user_id = :u AND gym_id = :g")
                .param("u", holder.id()).param("g", gym).query(Long.class).single()).isEqualTo(1);

        logLift(challenger, gym, "BENCH", "85", 3);

        assertThat(liveXp(challenger.id(), "PASSED")).isEqualTo(25);
        assertThat(liveXp(challenger.id(), "TOOK_FIRST")).isEqualTo(100);
        assertThat(earnedKeys(challenger.id())).contains("overtaker", "number_one", "podium", "bench_1_plate");
        assertThat(jdbc.sql("SELECT user_id FROM first_places WHERE gym_id = :g").param("g", gym)
                .query(UUID.class).list()).containsExactly(challenger.id());
    }

    @Test
    void deletingALiftTakesItsXpBackButKeepsTheBadges() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        UUID lift = logLift(lifter, gym, "DEADLIFT", "100", 5);
        long badgeXp = liveXp(lifter.id(), "ACHIEVEMENT");
        assertThat(badgeXp).isPositive();

        assertThat(call("DELETE", "/api/v1/lifts/" + lift, null, lifter.accessToken()).statusCode()).isEqualTo(204);

        assertThat(liveXp(lifter.id(), "LIFT")).isZero();
        assertThat(liveXp(lifter.id(), "FIRST_OF_DAY")).isZero();
        assertThat(earnedKeys(lifter.id())).contains("first_rep", "deadlift_2_plates");
        assertThat(progress(lifter).get("level").get("totalXp").asLong()).isEqualTo(badgeXp);
    }

    @Test
    void aModeratorRemovingALiftTakesBackWhatOnlyItUnlocked() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(lifter, gym, "SQUAT", "60", 5);
        UUID fake = logLift(lifter, gym, "SQUAT", "220", 1);
        call("PUT", "/api/v1/users/me/showcase", Map.of("keys", List.of("squat_5_plates")), lifter.accessToken());
        assertThat(earnedKeys(lifter.id())).contains("first_rep", "squat_1_plate", "squat_5_plates", "new_best");

        liftModeration.remove(fake);

        assertThat(earnedKeys(lifter.id())).contains("first_rep", "squat_1_plate")
                .doesNotContain("squat_5_plates", "squat_2_plates", "new_best");
        assertThat(jdbc.sql("SELECT count(*) FROM achievement_showcase WHERE user_id = :u")
                .param("u", lifter.id()).query(Long.class).single()).isZero();
        assertThat(liveXp(lifter.id(), "PERSONAL_BEST")).isZero();
        long expected = jdbc.sql("SELECT sum(amount) FROM xp_events WHERE user_id = :u AND reversed_at IS NULL")
                .param("u", lifter.id()).query(Long.class).single();
        assertThat(progress(lifter).get("level").get("totalXp").asLong()).isEqualTo(expected);
    }

    @Test
    void theShowcaseTakesUpToThreeEarnedBadges() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(lifter, gym, "SQUAT", "100", 5);

        HttpResponse<String> ok = call("PUT", "/api/v1/users/me/showcase",
                Map.of("keys", List.of("squat_2_plates", "first_rep")), lifter.accessToken());
        assertThat(ok.statusCode()).as(ok.body()).isEqualTo(200);
        assertThat(keys(body(ok).get("showcase"))).containsExactly("squat_2_plates", "first_rep");

        for (List<String> bad : List.of(List.of("warming_up"), List.of("first_rep", "first_rep"),
                List.of("nope"), List.of("first_rep", "squat_1_plate", "squat_2_plates", "number_one"))) {
            assertThat(call("PUT", "/api/v1/users/me/showcase", Map.of("keys", bad), lifter.accessToken()).statusCode())
                    .as(bad.toString()).isEqualTo(400);
        }
        assertThat(keys(read(lifter, "/api/v1/users/" + lifter.username() + "/achievements").get("showcase")))
                .containsExactly("squat_2_plates", "first_rep");

        HttpResponse<String> cleared = call("PUT", "/api/v1/users/me/showcase", Map.of("keys", List.of()),
                lifter.accessToken());
        assertThat(body(cleared).get("showcase")).isEmpty();
    }

    @Test
    void myPageListsEveryBadgeWithProgressAndMasksSecrets() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(lifter, gym, "BENCH", "40", 5);

        JsonNode page = read(lifter, "/api/v1/users/" + lifter.username() + "/achievements");

        // Premium achievements stay hidden until lift videos exist (Phase 7).
        assertThat(page.get("totalCount").asInt()).isEqualTo(53);
        assertThat(page.get("achievements")).hasSize(53);
        assertThat(keys(page.get("achievements"))).doesNotContain("champion", "caught_on_camera", "early_bird");
        JsonNode warmingUp = find(page.get("achievements"), "warming_up");
        assertThat(warmingUp.get("earned").asBoolean()).isFalse();
        assertThat(warmingUp.get("goal").get("current").asDouble()).isEqualTo(1);
        assertThat(warmingUp.get("goal").get("target").asDouble()).isEqualTo(10);
        JsonNode plates = find(page.get("achievements"), "bench_2_plates");
        assertThat(plates.get("goal").get("unit").asString()).isEqualTo("KG");
        List<JsonNode> secrets = new ArrayList<>();
        page.get("achievements").forEach(a -> {
            if (a.get("secret").asBoolean() && !a.get("earned").asBoolean()) {
                secrets.add(a);
            }
        });
        assertThat(secrets).isNotEmpty().allSatisfy(s -> {
            assertThat(s.get("name").asString()).isEqualTo("Secret badge");
            assertThat(s.get("key").asString()).startsWith("secret_");
            assertThat(absent(s.get("goal"))).isTrue();
        });
        assertThat(page.get("earnedCount").asInt()).isEqualTo(earnedKeys(lifter.id()).size());
    }

    private static JsonNode find(JsonNode achievements, String key) {
        for (JsonNode a : achievements) {
            if (a.get("key").asString().equals(key)) {
                return a;
            }
        }
        throw new AssertionError("no " + key);
    }

    @Test
    void othersSeeEarnedBadgesOnlyWhenTheyMaySeeTheProfile() throws Exception {
        TestAccount owner = signUp();
        TestAccount stranger = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(owner, gym, "SQUAT", "100", 5);
        call("PUT", "/api/v1/users/me/showcase", Map.of("keys", List.of("first_rep")), owner.accessToken());
        String path = "/api/v1/users/" + owner.username() + "/achievements";

        JsonNode open = read(stranger, path);
        assertThat(open.get("visible").asBoolean()).isTrue();
        assertThat(keys(open.get("showcase"))).containsExactly("first_rep");
        assertThat(open.get("achievements")).allSatisfy(a -> {
            assertThat(a.get("earned").asBoolean()).isTrue();
            assertThat(absent(a.get("goal"))).isTrue();
        });
        assertThat(open.get("achievements").size()).isEqualTo(earnedKeys(owner.id()).size());
        assertThat(open.toString()).doesNotContain("bodyWeight", "birthDate");

        setVisibility(owner, "FOLLOWERS");
        JsonNode closed = read(stranger, path);
        assertThat(closed.get("visible").asBoolean()).isFalse();
        assertThat(closed.get("showcase")).isEmpty();
        assertThat(closed.get("achievements")).isEmpty();
        assertThat(closed.get("level").get("level").asInt()).isGreaterThan(1);

        block(owner, stranger.username());
        assertThat(status(stranger, path)).isEqualTo(404);
    }

    @Test
    void followsAndPostsUnlockSocialBadges() throws Exception {
        TestAccount a = signUp();
        TestAccount b = signUp();

        follow(a, b.username());
        assertThat(earnedKeys(a.id())).contains("training_partner").doesNotContain("spotter");
        follow(b, a.username());
        assertThat(earnedKeys(a.id())).contains("spotter");
        assertThat(earnedKeys(b.id())).contains("spotter", "training_partner");

        textPost(a, "hello gym " + UUID.randomUUID(), null);
        assertThat(earnedKeys(a.id())).contains("hello_gym");
    }

    @Test
    void theTimeZoneMustBeAKnownZone() throws Exception {
        TestAccount lifter = signUp();

        assertThat(call("PUT", "/api/v1/users/me/time-zone", Map.of("timeZone", "Mars/Olympus_Mons"),
                lifter.accessToken()).statusCode()).isEqualTo(400);
        assertThat(call("PUT", "/api/v1/users/me/time-zone", Map.of("timeZone", "America/Chicago"),
                lifter.accessToken()).statusCode()).isEqualTo(204);
        assertThat(jdbc.sql("SELECT time_zone FROM user_progress WHERE user_id = :u").param("u", lifter.id())
                .query(String.class).single()).isEqualTo("America/Chicago");
    }

    @Test
    void theBackfillIsQuietAndRunningItTwiceChangesNothing() {
        UUID user = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        Instant start = Instant.now().minus(400, ChronoUnit.DAYS);
        for (int i = 0; i < 12; i++) {
            Fixtures.lift(jdbc, user, gym, LiftType.DEADLIFT, String.valueOf(100 + i), 3, "90", 30, Division.MEN,
                    VerificationStatus.UNVERIFIED, start.plus(i * 3L, ChronoUnit.DAYS));
        }

        engine.run(user, Check.forBackfill());
        long total = jdbc.sql("SELECT total_xp FROM user_progress WHERE user_id = :u").param("u", user)
                .query(Long.class).single();
        engine.run(user, Check.forBackfill());

        assertThat(earnedKeys(user)).contains("first_rep", "warming_up", "always_improving", "deadlift_2_plates");
        assertThat(jdbc.sql("SELECT count(*) FROM user_achievements WHERE user_id = :u AND seen_at IS NULL")
                .param("u", user).query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM notifications WHERE recipient_id = :u").param("u", user)
                .query(Long.class).single()).isZero();
        assertThat(jdbc.sql("SELECT total_xp FROM user_progress WHERE user_id = :u").param("u", user)
                .query(Long.class).single()).isEqualTo(total);
        assertThat(jdbc.sql("SELECT rules_version FROM user_progress WHERE user_id = :u").param("u", user)
                .query(Integer.class).single()).isEqualTo(ProgressEngine.RULES_VERSION);
        assertThat(jdbc.sql("SELECT level_seen = level FROM user_progress WHERE user_id = :u").param("u", user)
                .query(Boolean.class).single()).isTrue();
    }

    @Test
    void theDataExportHoldsTheProgress() throws Exception {
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Progress Gym " + UUID.randomUUID());
        logLift(lifter, gym, "SQUAT", "50", 5);

        JsonNode export = read(lifter, "/api/v1/users/me/export");

        JsonNode section = export.get("other").get("progress");
        assertThat(section.get("totalXp").asLong()).isPositive();
        assertThat(keys(section.get("achievements"))).contains("first_rep");
        assertThat(section.get("xp")).isNotEmpty();
    }
}
