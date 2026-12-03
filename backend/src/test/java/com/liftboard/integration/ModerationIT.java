package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.auth.domain.StaffRole;
import com.liftboard.common.text.ContentFilter;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * Reports, automatic hiding, the moderator actions and their audit trail, and the text filter
 * (docs/PLAN.md section 5.6, docs/adr/0015). Phase 5's definition of done, part one: every
 * moderator action appears in the audit log.
 */
class ModerationIT extends ModerationTestSupport {

    // ---- reports --------------------------------------------------------------------------------

    @Test
    void reportingIsIdempotentAndNeedsSomethingYouCanSee() throws Exception {
        TestAccount author = signUp();
        TestAccount reporter = signUp();
        TestAccount stranger = signUp();
        UUID post = UUID.fromString(textPost(author, "followers only " + UUID.randomUUID(), null).get("id").asString());
        follow(reporter, author.username());

        assertThat(report(reporter, "POST", post, null, "SPAM")).isEqualTo(202);
        assertThat(report(reporter, "POST", post, null, "HATE")).isEqualTo(202);
        assertThat(reportStatuses("POST", post)).hasSize(1);
        // A followers-only post is invisible to a stranger, so they cannot report it either.
        assertThat(report(stranger, "POST", post, null, "SPAM")).isEqualTo(404);
        assertThat(report(author, "POST", post, null, "SPAM")).isEqualTo(400);
        assertThat(report(reporter, "POST", UUID.randomUUID(), null, "SPAM")).isEqualTo(404);
        assertThat(report(reporter, "POST", null, null, "SPAM")).isEqualTo(400);
        assertThat(report(reporter, "USER", null, null, "SPAM")).isEqualTo(400);
    }

    @Test
    void aProfileCanBeReportedEvenAcrossABlock() throws Exception {
        TestAccount harasser = signUp();
        TestAccount victim = signUp();
        block(victim, harasser.username());
        assertThat(report(victim, "USER", null, harasser.username(), "HARASSMENT")).isEqualTo(202);
        assertThat(report(victim, "USER", null, victim.username(), "SPAM")).isEqualTo(400);
        assertThat(report(victim, "USER", null, "nobody_" + UUID.randomUUID().toString().substring(0, 8), "SPAM"))
                .isEqualTo(404);
    }

    @Test
    void liftsOnABoardCanBeReportedButNotYourOwn() throws Exception {
        TestAccount lifter = signUp();
        TestAccount other = signUp();
        UUID gym = Fixtures.gym(jdbc, "Report Gym " + UUID.randomUUID());
        UUID lift = logLift(lifter, gym, "DEADLIFT", "300", 1);
        assertThat(report(other, "LIFT", lift, null, "FAKE_LIFT")).isEqualTo(202);
        assertThat(report(lifter, "LIFT", lift, null, "FAKE_LIFT")).isEqualTo(400);
    }

    @Test
    void threeDifferentReportersHideAPostUntilAModeratorKeepsIt() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount author = signUp();
        UUID gym = Fixtures.gym(jdbc, "Hide Gym " + UUID.randomUUID());
        UUID post = UUID.fromString(textPost(author, "public post " + UUID.randomUUID(), gym).get("id").asString());
        TestAccount viewer = signUp();
        assertThat(status(viewer, "/api/v1/posts/" + post)).isEqualTo(200);

        report(signUp(), "POST", post, null, "SPAM");
        report(signUp(), "POST", post, null, "SPAM");
        assertThat(status(viewer, "/api/v1/posts/" + post)).isEqualTo(200);
        report(signUp(), "POST", post, null, "HATE");
        // Hidden from everyone, its author too, until a moderator looks.
        assertThat(status(viewer, "/api/v1/posts/" + post)).isEqualTo(404);
        assertThat(status(author, "/api/v1/posts/" + post)).isEqualTo(404);
        assertThat(auditCount("CONTENT_AUTO_HIDDEN", null, post)).isEqualTo(1);

        JsonNode queue = adminRead(moderator, "/reports?limit=100");
        assertThat(queue.get("items").findValuesAsString("targetId")).contains(post.toString());
        JsonNode reported = adminRead(moderator, "/reports/POST/" + post);
        assertThat(reported.get("post").get("hiddenReason").asString()).isEqualTo("REPORTS");
        assertThat(reported.get("reports").size()).isEqualTo(3);

        adminAction(moderator, "/reports/POST/" + post + "/dismiss", Map.of("note", "fine"));
        assertThat(status(viewer, "/api/v1/posts/" + post)).isEqualTo(200);
        assertThat(reportStatuses("POST", post)).containsOnly("DISMISSED");
        // The moderator's decision is final: more reports no longer hide it.
        for (int i = 0; i < 3; i++) {
            report(signUp(), "POST", post, null, "SPAM");
        }
        assertThat(status(viewer, "/api/v1/posts/" + post)).isEqualTo(200);
        assertThat(auditCount("REPORTS_DISMISSED", moderator.account().id(), post)).isEqualTo(1);
    }

    // ---- moderator actions ----------------------------------------------------------------------

    @Test
    void hidingAndRestoringAPostAndAComment() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount author = signUp();
        TestAccount commenter = signUp();
        UUID gym = Fixtures.gym(jdbc, "Act Gym " + UUID.randomUUID());
        String post = textPost(author, "post " + UUID.randomUUID(), gym).get("id").asString();
        String commentId = body(call("POST", "/api/v1/posts/" + post + "/comments", Map.of("body", "rude words"),
                commenter.accessToken())).get("id").asString();
        report(signUp(), "COMMENT", UUID.fromString(commentId), null, "HARASSMENT");

        adminAction(moderator, "/comments/" + commentId + "/hide", Map.of("note", "harassment"));
        assertThat(read(author, "/api/v1/posts/" + post + "/comments").get("comments").size()).isZero();
        assertThat(read(author, "/api/v1/posts/" + post).get("commentCount").asInt()).isZero();
        assertThat(reportStatuses("COMMENT", UUID.fromString(commentId))).containsOnly("ACTIONED");
        assertThat(admin(moderator, "POST", "/comments/" + commentId + "/hide", Map.of()).statusCode()).isEqualTo(409);
        adminAction(moderator, "/comments/" + commentId + "/restore", null);
        assertThat(read(author, "/api/v1/posts/" + post + "/comments").get("comments").size()).isEqualTo(1);
        assertThat(read(author, "/api/v1/posts/" + post).get("commentCount").asInt()).isEqualTo(1);

        adminAction(moderator, "/posts/" + post + "/hide", null);
        assertThat(status(commenter, "/api/v1/posts/" + post)).isEqualTo(404);
        assertThat(postIds(read(author, "/api/v1/users/" + author.username() + "/posts"))).doesNotContain(post);
        assertThat(inboxTypes(author)).contains("CONTENT_REMOVED");
        assertThat(inboxTypes(commenter)).contains("CONTENT_REMOVED");
        adminAction(moderator, "/posts/" + post + "/restore", null);
        assertThat(status(commenter, "/api/v1/posts/" + post)).isEqualTo(200);
        assertThat(admin(moderator, "POST", "/posts/" + post + "/restore", null).statusCode()).isEqualTo(409);
        assertThat(admin(moderator, "POST", "/posts/" + UUID.randomUUID() + "/hide", null).statusCode()).isEqualTo(404);
    }

    @Test
    void removingAFakeLiftTakesItOffEveryBoard() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount cheat = signUp();
        TestAccount honest = signUp();
        UUID gym = Fixtures.gym(jdbc, "Fake Gym " + UUID.randomUUID());
        logLift(honest, gym, "BENCH", "120", 1);
        UUID fake = logLift(cheat, gym, "BENCH", "400", 1);
        recordPost(cheat, fake, "easy");
        assertThat(firstOnBoard(honest, gym)).isEqualTo(cheat.username());
        report(honest, "LIFT", fake, null, "FAKE_LIFT");

        adminAction(moderator, "/lifts/" + fake + "/remove", Map.of("note", "impossible"));
        assertThat(firstOnBoard(honest, gym)).isEqualTo(honest.username());
        assertThat(jdbc.sql("SELECT count(*) FROM lifts WHERE id = :id").param("id", fake).query(Integer.class).single())
                .isZero();
        assertThat(jdbc.sql("SELECT count(*) FROM posts WHERE lift_id = :id").param("id", fake)
                .query(Integer.class).single()).isZero();
        assertThat(reportStatuses("LIFT", fake)).containsOnly("ACTIONED");
        assertThat(inboxTypes(cheat)).contains("CONTENT_REMOVED");
        String details = jdbc.sql("SELECT details::text FROM audit_log WHERE action = 'LIFT_REMOVED' AND target_id = :id")
                .param("id", fake.toString()).query(String.class).single();
        assertThat(details).contains("BENCH").contains("400").contains("impossible");
        assertThat(admin(moderator, "POST", "/lifts/" + fake + "/remove", null).statusCode()).isEqualTo(404);
    }

    @Test
    void flaggedLiftsWaitUntilAModeratorKeepsThem() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount lifter = signUp();
        UUID gym = Fixtures.gymAt(jdbc, "Far Gym " + UUID.randomUUID(), 10.0, 10.0);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gymId", gym.toString());
        body.put("liftType", "SQUAT");
        body.put("weightKg", new BigDecimal("140"));
        body.put("reps", 2);
        body.put("bodyWeightKg", new BigDecimal("80"));
        body.put("latitude", 11.0);
        body.put("longitude", 11.0);
        HttpResponse<String> logged = call("POST", "/api/v1/lifts", body, lifter.accessToken());
        assertThat(logged.statusCode()).isEqualTo(201);
        String lift = body(logged).get("id").asString();

        assertThat(flaggedIds(moderator)).contains(lift);
        assertThat(adminRead(moderator, "/overview").get("flaggedLifts").asLong()).isPositive();
        adminAction(moderator, "/lifts/" + lift + "/keep", Map.of());
        assertThat(flaggedIds(moderator)).doesNotContain(lift);
        assertThat(auditCount("LIFT_KEPT", moderator.account().id(), lift)).isEqualTo(1);
    }

    @Test
    void clearingAProfileRemovesItsNameBioAndPhoto() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount user = signUp();
        call("PATCH", "/api/v1/users/me", Map.of("displayName", "Rude Name", "bio", "rude bio"), user.accessToken());
        report(signUp(), "USER", null, user.username(), "HATE");

        adminAction(moderator, "/users/" + user.id() + "/clear-profile", Map.of());
        JsonNode me = read(user, "/api/v1/users/me");
        assertThat(me.get("displayName").isNull()).isTrue();
        assertThat(me.get("bio").isNull()).isTrue();
        assertThat(reportStatuses("USER", user.id())).containsOnly("ACTIONED");
        assertThat(inboxTypes(user)).contains("CONTENT_REMOVED");
        JsonNode found = adminRead(moderator, "/users?q=" + user.username());
        assertThat(found.get("items").findValuesAsString("username")).containsExactly(user.username());
    }

    @Test
    void gymSuggestionsAndReportsAreDecidedOnce() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        TestAccount user = signUp();
        String name = "Brand New Gym " + UUID.randomUUID().toString().substring(0, 8);
        HttpResponse<String> suggested = call("POST", "/api/v1/gyms/suggestions",
                Map.of("name", name, "latitude", 20.5, "longitude", 20.5), user.accessToken());
        assertThat(suggested.statusCode()).as(suggested.body()).isIn(201, 202);
        UUID closing = Fixtures.gym(jdbc, "Closing Gym " + UUID.randomUUID());
        HttpResponse<String> reported = call("POST", "/api/v1/gyms/" + closing + "/reports",
                Map.of("reason", "CLOSED"), user.accessToken());
        assertThat(reported.statusCode()).as(reported.body()).isIn(201, 202, 204);

        // The shared test database holds older pending submissions, so find these two by their data.
        assertThat(adminRead(moderator, "/gym-submissions?limit=100").get("items").size()).isPositive();
        String suggestionId = jdbc.sql("SELECT id FROM gym_submissions WHERE name = :name").param("name", name)
                .query(UUID.class).single().toString();
        String reportId = jdbc.sql("SELECT id FROM gym_submissions WHERE gym_id = :gym").param("gym", closing)
                .query(UUID.class).single().toString();

        JsonNode added = body(admin(moderator, "POST", "/gym-submissions/" + suggestionId + "/approve", null));
        assertThat(added.get("outcome").asString()).isEqualTo("GYM_ADDED");
        assertThat(jdbc.sql("SELECT status FROM gyms WHERE id = :id")
                .param("id", UUID.fromString(added.get("gymId").asString())).query(String.class).single())
                .isEqualTo("ACTIVE");
        JsonNode closed = body(admin(moderator, "POST", "/gym-submissions/" + reportId + "/approve", null));
        assertThat(closed.get("outcome").asString()).isEqualTo("GYM_CLOSED");
        assertThat(jdbc.sql("SELECT status FROM gyms WHERE id = :id").param("id", closing).query(String.class).single())
                .isEqualTo("CLOSED");
        assertThat(admin(moderator, "POST", "/gym-submissions/" + reportId + "/reject", null).statusCode())
                .isEqualTo(409);
        assertThat(auditCount("GYM_SUBMISSION_APPROVED", moderator.account().id(), suggestionId)).isEqualTo(1);
    }

    // ---- the definition of done ----------------------------------------------------------------

    @Test
    void everyModeratorActionAppearsInTheAuditLog() throws Exception {
        Staff moderator = staff(StaffRole.MODERATOR);
        UUID actor = moderator.account().id();
        TestAccount author = signUp();
        TestAccount other = signUp();
        UUID gym = Fixtures.gym(jdbc, "Audit Gym " + UUID.randomUUID());
        String post = textPost(author, "audit post " + UUID.randomUUID(), gym).get("id").asString();
        String comment = body(call("POST", "/api/v1/posts/" + post + "/comments", Map.of("body", "c"),
                other.accessToken())).get("id").asString();
        UUID keptLift = logLift(author, gym, "SQUAT", "100", 1);
        UUID removedLift = logLift(author, gym, "BENCH", "60", 1);
        report(other, "POST", UUID.fromString(post), null, "SPAM");
        String submission = suggestGym(other);
        String rejected = suggestGym(other);

        Map<String, String> actions = new LinkedHashMap<>();
        actions.put("/posts/" + post + "/hide", "POST_HIDDEN:" + post);
        actions.put("/posts/" + post + "/restore", "POST_RESTORED:" + post);
        actions.put("/comments/" + comment + "/hide", "COMMENT_HIDDEN:" + comment);
        actions.put("/comments/" + comment + "/restore", "COMMENT_RESTORED:" + comment);
        actions.put("/lifts/" + keptLift + "/keep", "LIFT_KEPT:" + keptLift);
        actions.put("/lifts/" + removedLift + "/remove", "LIFT_REMOVED:" + removedLift);
        actions.put("/users/" + author.id() + "/clear-profile", "PROFILE_CLEARED:" + author.id());
        actions.put("/users/" + author.id() + "/ban", "USER_BANNED:" + author.id());
        actions.put("/users/" + author.id() + "/unban", "USER_UNBANNED:" + author.id());

        // Reports on the post are reopened by a fresh report so the dismissal has something to close.
        for (Map.Entry<String, String> action : actions.entrySet()) {
            Object body = action.getKey().endsWith("/ban") ? Map.of("reason", "test") : Map.of("note", "audit test");
            adminAction(moderator, action.getKey(), body);
        }
        report(signUp(), "POST", UUID.fromString(post), null, "SPAM");
        adminAction(moderator, "/reports/POST/" + post + "/dismiss", Map.of());
        actions.put("dismiss", "REPORTS_DISMISSED:" + post);
        assertThat(admin(moderator, "POST", "/gym-submissions/" + submission + "/approve", null).statusCode())
                .isEqualTo(200);
        actions.put("approve", "GYM_SUBMISSION_APPROVED:" + submission);
        assertThat(admin(moderator, "POST", "/gym-submissions/" + rejected + "/reject", null).statusCode())
                .isEqualTo(200);
        actions.put("reject", "GYM_SUBMISSION_REJECTED:" + rejected);

        for (String expected : actions.values()) {
            String[] parts = expected.split(":", 2);
            assertThat(auditCount(parts[0], actor, parts[1])).as(expected).isEqualTo(1);
        }
        // Every entry the moderator caused is visible to an admin on the audit page, with the IP hashed.
        Staff admin = staff(StaffRole.ADMIN);
        JsonNode log = adminRead(admin, "/audit-log?limit=100");
        List<String> actionsSeen = log.get("entries").findValuesAsString("action");
        assertThat(actionsSeen).contains("POST_HIDDEN", "USER_BANNED", "LIFT_REMOVED", "GYM_SUBMISSION_REJECTED");
        assertThat(log.toString()).doesNotContain("ipHash").doesNotContain(clientIp);
        assertThat(jdbc.sql("SELECT count(*) FROM audit_log WHERE actor_id = :id AND ip_hash IS NULL")
                .param("id", actor).query(Integer.class).single()).isZero();
    }

    // ---- the text filter ------------------------------------------------------------------------

    @Test
    void slursAndSpamAreRefusedEverywhereUsersWrite() throws Exception {
        String slur = firstBlockedTerm();
        TestAccount user = signUp();
        UUID gym = Fixtures.gym(jdbc, "Filter Gym " + UUID.randomUUID());

        HttpResponse<String> post = call("POST", "/api/v1/posts", Map.of("body", "you " + slur), user.accessToken());
        assertField(post, "body");
        HttpResponse<String> links = call("POST", "/api/v1/posts",
                Map.of("body", "https://a.example https://b.example https://c.example"), user.accessToken());
        assertField(links, "body");
        String target = textPost(user, "fine post " + UUID.randomUUID(), gym).get("id").asString();
        assertField(call("POST", "/api/v1/posts/" + target + "/comments", Map.of("body", slur + "!!"),
                user.accessToken()), "body");
        assertField(call("PATCH", "/api/v1/users/me", Map.of("displayName", slur), user.accessToken()), "displayName");
        assertField(call("PATCH", "/api/v1/users/me", Map.of("bio", "I am a " + slur), user.accessToken()), "bio");
        Map<String, Object> signup = signupForm(newEmail(), "x" + slur);
        assertField(call("POST", "/api/v1/auth/signup", signup, null), "username");
        // Ordinary swearing is fine.
        assertThat(call("POST", "/api/v1/posts", Map.of("body", "damn, that was a heavy set " + UUID.randomUUID()),
                user.accessToken()).statusCode()).isEqualTo(201);
    }

    @Test
    void theSameTextAgainCountsAsSpam() throws Exception {
        TestAccount user = signUp();
        String text = "same text " + UUID.randomUUID();
        textPost(user, text, null);
        assertField(call("POST", "/api/v1/posts", Map.of("body", text), user.accessToken()), "body");

        String target = textPost(user, "target " + UUID.randomUUID(), null).get("id").asString();
        for (int i = 0; i < 3; i++) {
            assertThat(call("POST", "/api/v1/posts/" + target + "/comments", Map.of("body", "beast mode"),
                    user.accessToken()).statusCode()).isEqualTo(201);
        }
        assertField(call("POST", "/api/v1/posts/" + target + "/comments", Map.of("body", "beast mode"),
                user.accessToken()), "body");
    }

    // ---- helpers --------------------------------------------------------------------------------

    private static String firstBlockedTerm() throws Exception {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                ContentFilter.class.getResourceAsStream(ContentFilter.TERMS_RESOURCE), StandardCharsets.UTF_8))) {
            return reader.lines().map(String::strip).filter(l -> l.startsWith("!")).findFirst().orElseThrow()
                    .substring(1);
        }
    }

    private void assertField(HttpResponse<String> response, String field) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(body(response).get("errors").findValuesAsString("field")).contains(field);
    }

    private List<String> inboxTypes(TestAccount who) throws Exception {
        return read(who, "/api/v1/notifications").get("items").findValuesAsString("type");
    }

    private String firstOnBoard(TestAccount viewer, UUID gym) throws Exception {
        return read(viewer, "/api/v1/gyms/" + gym + "/leaderboard?board=BENCH").get("rows").get(0).get("lifter")
                .get("username").asString();
    }

    private List<String> flaggedIds(Staff moderator) throws Exception {
        return adminRead(moderator, "/lifts/flagged?limit=100").get("lifts").findValuesAsString("id");
    }

    private String suggestGym(TestAccount user) throws Exception {
        String name = "Suggested " + UUID.randomUUID().toString().substring(0, 8);
        HttpResponse<String> response = call("POST", "/api/v1/gyms/suggestions",
                Map.of("name", name, "latitude", 30.5, "longitude", 30.5), user.accessToken());
        assertThat(response.statusCode()).as(response.body()).isIn(201, 202);
        return jdbc.sql("SELECT id FROM gym_submissions WHERE name = :name").param("name", name)
                .query(UUID.class).single().toString();
    }

}
