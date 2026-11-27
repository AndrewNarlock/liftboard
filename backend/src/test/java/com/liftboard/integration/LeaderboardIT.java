package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.leaderboard.domain.BoardEntry;
import com.liftboard.leaderboard.domain.BoardQuery;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.LeaderboardStore;
import com.liftboard.leaderboard.domain.RecordHolder;
import com.liftboard.lifts.domain.LiftChanged;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

/**
 * Gym boards, "Beat this", records, filter options and lifter stats over HTTP (docs/PLAN.md
 * sections 5.3 and 13.10). Each test uses its own gym.
 */
class LeaderboardIT extends IntegrationTest {

    private static final VerificationStatus UNVERIFIED = VerificationStatus.UNVERIFIED;

    @Autowired
    private JdbcClient jdbc;

    @Autowired
    private LeaderboardStore store;

    private TestAccount viewer;
    private UUID gym;
    private Instant now;

    @BeforeEach
    void setUp() throws Exception {
        viewer = signUp();
        gym = Fixtures.gym(jdbc, "Board IT " + UUID.randomUUID());
        now = Instant.now().truncatedTo(ChronoUnit.MILLIS);
    }

    @Test
    void lifterAppearOnceRankedByEstimateWithEarlierLiftsWinningTies() throws Exception {
        TestAccount first = signUp();
        TestAccount second = signUp();
        recordBodyWeight(viewer, "80");
        recordBodyWeight(first, "80");
        recordBodyWeight(second, "80");
        log(first, "SQUAT", "100", 5);        // 116.67
        log(second, "SQUAT", "116.67", 1);    // 116.67, later: second place
        log(viewer, "SQUAT", "90", 1);
        log(viewer, "SQUAT", "100", 1);       // the viewer's best counts once

        JsonNode board = board("board=SQUAT");

        assertThat(usernames(board)).containsExactly(first.username(), second.username(), viewer.username());
        assertThat(board.get("rows").get(0).get("scoreKg").decimalValue()).isEqualByComparingTo("116.67");
        assertThat(board.get("rows").get(0).get("weightKg").decimalValue()).isEqualByComparingTo("100");
        assertThat(board.get("rows").get(0).get("reps").asInt()).isEqualTo(5);
        assertThat(board.get("rows").get(0).get("rank").asLong()).isEqualTo(1);
        assertThat(board.get("rows").get(2).get("isViewer").asBoolean()).isTrue();
        assertThat(board.get("viewer").get("rank").asLong()).isEqualTo(3);
        assertThat(board.get("viewer").get("scoreKg").decimalValue()).isEqualByComparingTo("100");
        assertThat(board.get("tier").asString()).isEqualTo("UNVERIFIED");
        assertThat(board.get("rows").get(0).has("userId")).as("users are identified by username").isFalse();
        JsonNode row = board.get("rows").get(0);
        assertThat(row.get("ageGroup").asString()).isEqualTo("AGE_30_34");
        assertThat(row.get("weightClass").asString()).isEqualTo("83");
        assertThat(row.has("bodyweightKg") || row.has("age") || row.has("birthDate")).isFalse();
    }

    @Test
    void filtersUseTheBracketAtTheTimeOfTheLift() throws Exception {
        UUID young = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID older = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID woman = Fixtures.user(jdbc, Division.WOMEN, true, false);
        UUID heavy = Fixtures.user(jdbc, Division.MEN, true, false);
        lift(young, LiftType.BENCH, "100", 1, "82", 24, Division.MEN, now);
        lift(older, LiftType.BENCH, "110", 3, "83", 25, Division.MEN, now.minus(Duration.ofDays(400)));
        lift(woman, LiftType.BENCH, "90", 1, "63", 30, Division.WOMEN, now);
        lift(heavy, LiftType.BENCH, "150", 1, "83.01", 40, Division.MEN, now);

        assertThat(rowsOf(board("board=BENCH&division=MEN"))).containsExactly(heavy, older, young);
        assertThat(rowsOf(board("board=BENCH&ageGroup=AGE_18_24"))).containsExactly(young);
        assertThat(rowsOf(board("board=BENCH&division=MEN&weightClass=83"))).containsExactly(older, young);
        assertThat(rowsOf(board("board=BENCH&division=MEN&weightClass=93"))).containsExactly(heavy);
        assertThat(rowsOf(board("board=BENCH&division=WOMEN&weightClass=63"))).containsExactly(woman);
        assertThat(rowsOf(board("board=BENCH&range=THIS_YEAR"))).doesNotContain(older).contains(young, woman, heavy);
        assertThat(rowsOf(board("board=BENCH&singlesOnly=true"))).containsExactly(heavy, young, woman);
        assertThat(rowsOf(board("board=BENCH&division=MEN&weightClass=" + enc("120+")))).isEmpty();
    }

    @Test
    void badFiltersAreRefused() throws Exception {
        assertField(boardResponse("board=SQUAT&weightClass=83"), "weightClass");
        assertField(boardResponse("board=SQUAT&division=WOMEN&weightClass=83"), "weightClass");
        assertField(boardResponse("board=SQUAT&cursor=nope"), "cursor");
        assertField(boardResponse("board=SQUAT&limit=0"), "limit");
        assertField(boardResponse("board=SQUAT&limit=101"), "limit");
        assertThat(boardResponse("board=CURL").statusCode()).isEqualTo(400);
        assertThat(boardResponse("").statusCode()).as("board is required").isEqualTo(400);
        assertThat(call("GET", "/api/v1/gyms/" + UUID.randomUUID() + "/leaderboard?board=SQUAT", null,
                viewer.accessToken()).statusCode()).isEqualTo(404);
        assertThat(call("GET", "/api/v1/gyms/" + gym + "/leaderboard?board=SQUAT", null, null).statusCode()).isEqualTo(401);
    }

    @Test
    void theVerifiedBoardIsSwitchedOffUntilVideosShip() throws Exception {
        HttpResponse<String> verified = boardResponse("board=SQUAT&tier=VERIFIED");
        assertThat(verified.statusCode()).isEqualTo(404);
        assertThat(call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=SQUAT&tier=VERIFIED", null,
                viewer.accessToken()).statusCode()).isEqualTo(404);
        JsonNode options = body(call("GET", "/api/v1/leaderboard/options", null, viewer.accessToken()));
        assertThat(options.get("verifiedBoardEnabled").asBoolean()).isFalse();
        assertThat(options.get("ageGroups").get(0).get("label").asString()).isEqualTo("18-24");
        assertThat(options.get("divisions").size()).isEqualTo(3);
        assertThat(options.get("divisions").get(1).get("division").asString()).isEqualTo("WOMEN");
        assertThat(options.get("divisions").get(1).get("weightClasses").get(7).get("code").asString()).isEqualTo("84+");
    }

    @Test
    void bothTiersAreRankedSeparatelyByTheStore() {
        // The Verified board's queries exist now; only the API keeps it hidden (feature flag).
        UUID both = Fixtures.user(jdbc, Division.OPEN, true, false);
        UUID other = Fixtures.user(jdbc, Division.OPEN, true, false);
        lift(both, LiftType.DEADLIFT, "250", 1, "100", 30, Division.OPEN, VerificationStatus.VERIFIED, now);
        lift(both, LiftType.DEADLIFT, "270", 1, "100", 30, Division.OPEN, UNVERIFIED, now);
        lift(other, LiftType.DEADLIFT, "260", 1, "100", 30, Division.OPEN, UNVERIFIED, now);

        List<BoardEntry> verified = store.page(BoardQuery.unfiltered(gym, BoardType.DEADLIFT,
                VerificationStatus.VERIFIED, null), null, 10).entries();
        List<BoardEntry> unverified = store.page(BoardQuery.unfiltered(gym, BoardType.DEADLIFT, UNVERIFIED, null), null, 10)
                .entries();

        assertThat(verified).extracting(BoardEntry::userId).containsExactly(both);
        assertThat(verified.getFirst().scoreKg()).isEqualByComparingTo("250");
        assertThat(unverified).extracting(BoardEntry::userId).containsExactly(both, other);
        assertThat(unverified.getFirst().scoreKg()).as("the best lift without a video").isEqualByComparingTo("270");

        store.refresh(new LiftChanged(both, gym, LiftType.DEADLIFT, VerificationStatus.VERIFIED));
        List<RecordHolder> verifiedRecords = store.recordHolders(gym, VerificationStatus.VERIFIED);
        assertThat(verifiedRecords).extracting(RecordHolder::userId).containsExactly(both);
        assertThat(verifiedRecords.getFirst().tier()).isEqualTo(VerificationStatus.VERIFIED);
    }

    @Test
    void hiddenLiftersAreLeftOutAndHiddenBodyStatsStayHidden() throws Exception {
        UUID optedOut = Fixtures.user(jdbc, Division.MEN, false, false);
        UUID private1 = Fixtures.user(jdbc, Division.MEN, true, true);
        UUID open = Fixtures.user(jdbc, Division.MEN, true, false);
        lift(optedOut, LiftType.OHP, "100", 1, "80", 30, Division.MEN, now);
        lift(private1, LiftType.OHP, "90", 1, "80", 30, Division.MEN, now);
        lift(open, LiftType.OHP, "80", 1, "80", 30, Division.MEN, now);

        JsonNode all = board("board=OHP");
        assertThat(rowsOf(all)).containsExactly(private1, open);
        assertThat(all.get("rows").get(0).get("ageGroup").isNull()).isTrue();
        assertThat(all.get("rows").get(0).get("weightClass").isNull()).isTrue();
        assertThat(all.get("rows").get(0).get("division").asString()).isEqualTo("MEN");
        assertThat(all.get("rows").get(1).get("ageGroup").asString()).isEqualTo("AGE_30_34");
        // Filtering by bracket would reveal a hidden bracket, so those lifters are left out.
        assertThat(rowsOf(board("board=OHP&ageGroup=AGE_30_34"))).containsExactly(open);
        assertThat(rowsOf(board("board=OHP&division=MEN&weightClass=83"))).containsExactly(open);
        assertThat(rowsOf(board("board=OHP&division=MEN"))).as("division is public").containsExactly(private1, open);
    }

    @Test
    void lifterWhoHidesBodyStatsStillSeesThemselvesInTheirBracket() throws Exception {
        call("PATCH", "/api/v1/users/me", Map.of("hideBodyStats", true), viewer.accessToken());
        recordBodyWeight(viewer, "80");
        log(viewer, "SQUAT", "100", 1);

        JsonNode filtered = board("board=SQUAT&ageGroup=AGE_30_34");

        assertThat(usernames(filtered)).containsExactly(viewer.username());
        assertThat(filtered.get("rows").get(0).get("ageGroup").asString()).isEqualTo("AGE_30_34");
        assertThat(filtered.get("viewer").get("rank").asLong()).isEqualTo(1);
    }

    @Test
    void theTotalBoardSumsBestSquatBenchAndDeadlift() throws Exception {
        UUID complete = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID missingDeadlift = Fixtures.user(jdbc, Division.MEN, true, false);
        lift(complete, LiftType.SQUAT, "200", 1, "90", 30, Division.MEN, now.minus(Duration.ofDays(2)));
        lift(complete, LiftType.SQUAT, "180", 1, "90", 30, Division.MEN, now.minus(Duration.ofDays(1)));
        lift(complete, LiftType.BENCH, "140", 1, "90", 30, Division.MEN, now.minus(Duration.ofDays(1)));
        lift(complete, LiftType.DEADLIFT, "250", 1, "90", 30, Division.MEN, now);
        lift(complete, LiftType.OHP, "100", 1, "90", 30, Division.MEN, now);
        lift(missingDeadlift, LiftType.SQUAT, "300", 1, "90", 30, Division.MEN, now);
        lift(missingDeadlift, LiftType.BENCH, "200", 1, "90", 30, Division.MEN, now);

        JsonNode board = board("board=TOTAL");

        assertThat(rowsOf(board)).containsExactly(complete);
        JsonNode row = board.get("rows").get(0);
        assertThat(row.get("scoreKg").decimalValue()).isEqualByComparingTo("590");
        assertThat(row.get("squatKg").decimalValue()).isEqualByComparingTo("200");
        assertThat(row.get("benchKg").decimalValue()).isEqualByComparingTo("140");
        assertThat(row.get("deadliftKg").decimalValue()).isEqualByComparingTo("250");
        assertThat(row.get("weightKg").isNull()).isTrue();
        assertThat(row.get("liftId").isNull()).isTrue();
    }

    @Test
    void pagesFollowEachOtherWithoutGapsOrRepeats() throws Exception {
        List<UUID> expected = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            UUID user = Fixtures.user(jdbc, Division.OPEN, true, false);
            lift(user, LiftType.SQUAT, Integer.toString(200 - i * 10), 1, "80", 30, Division.OPEN, now);
            expected.add(user);
        }

        List<UUID> seen = new ArrayList<>();
        List<Long> ranks = new ArrayList<>();
        String cursor = null;
        do {
            JsonNode page = board("board=SQUAT&limit=3" + (cursor == null ? "" : "&cursor=" + cursor));
            assertThat(page.get("rows").size()).isLessThanOrEqualTo(3);
            seen.addAll(rowsOf(page));
            page.get("rows").forEach(r -> ranks.add(r.get("rank").asLong()));
            cursor = page.hasNonNull("nextCursor") ? page.get("nextCursor").asString() : null;
        } while (cursor != null);

        assertThat(seen).containsExactlyElementsOf(expected);
        assertThat(ranks).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L);
    }

    @Test
    void beatThisShowsTheNumberToBeatInMyBracket() throws Exception {
        recordBodyWeight(viewer, "80");
        log(viewer, "BENCH", "100", 1);
        UUID rival = Fixtures.user(jdbc, Division.OPEN, true, false);
        UUID otherBracket = Fixtures.user(jdbc, Division.OPEN, true, false);
        lift(rival, LiftType.BENCH, "120", 1, "82", 33, Division.OPEN, now);
        lift(otherBracket, LiftType.BENCH, "200", 1, "120", 33, Division.OPEN, now);

        JsonNode card = body(call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=BENCH", null,
                viewer.accessToken()));

        assertThat(card.get("bracket").get("division").asString()).isEqualTo("OPEN");
        assertThat(card.get("bracket").get("ageGroup").asString()).isEqualTo("AGE_30_34");
        assertThat(card.get("bracket").get("weightClass").asString()).isEqualTo("83");
        assertThat(card.get("leader").get("lifter").get("username").asString()).isEqualTo(Fixtures.username(jdbc, rival));
        assertThat(card.get("you").get("rank").asLong()).isEqualTo(2);
        assertThat(card.get("youLead").asBoolean()).isFalse();
        assertThat(card.get("gapKg").decimalValue()).isEqualByComparingTo("20");
        assertThat(card.get("targets").get(0).get("reps").asInt()).isEqualTo(1);
        assertThat(card.get("targets").get(0).get("weightKg").decimalValue()).isEqualByComparingTo("120.5");

        log(viewer, "BENCH", "125", 1);
        JsonNode leading = body(call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=BENCH", null,
                viewer.accessToken()));
        assertThat(leading.get("youLead").asBoolean()).isTrue();
        assertThat(leading.get("gapKg").decimalValue()).isEqualByComparingTo("5");
        assertThat(leading.get("targets").size()).isZero();

        JsonNode empty = body(call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=OHP", null,
                viewer.accessToken()));
        assertThat(empty.get("leader").isNull()).isTrue();
        assertThat(empty.get("youLead").asBoolean()).isFalse();
    }

    @Test
    void recordsAndRecordsHeldFollowTheBoards() throws Exception {
        TestAccount holder = signUp();
        recordBodyWeight(holder, "90");
        recordBodyWeight(viewer, "90");
        String holderLift = log(holder, "SQUAT", "180", 1).get("id").asString();
        log(viewer, "SQUAT", "170", 1);
        log(viewer, "BENCH", "120", 1);

        JsonNode records = body(call("GET", "/api/v1/gyms/" + gym + "/records", null, viewer.accessToken()));
        assertThat(records.get("records").size()).isEqualTo(2);
        assertThat(recordFor(records, "SQUAT").get("lifter").get("username").asString()).isEqualTo(holder.username());
        assertThat(recordFor(records, "SQUAT").get("tier").asString()).isEqualTo("UNVERIFIED");
        assertThat(recordFor(records, "SQUAT").get("e1rmKg").decimalValue()).isEqualByComparingTo("180");
        assertThat(recordFor(records, "BENCH").get("lifter").get("username").asString()).isEqualTo(viewer.username());
        assertThat(usernames(board("board=SQUAT")).getFirst()).as("same as the board's first place")
                .isEqualTo(holder.username());

        JsonNode stats = body(call("GET", "/api/v1/users/" + holder.username() + "/lift-stats", null, viewer.accessToken()));
        assertThat(stats.get("records").size()).isEqualTo(1);
        assertThat(stats.get("records").get(0).get("gymId").asString()).isEqualTo(gym.toString());
        assertThat(stats.get("records").get(0).get("gymName").asString()).startsWith("Board IT ");

        call("DELETE", "/api/v1/lifts/" + holderLift, null, holder.accessToken());

        JsonNode after = body(call("GET", "/api/v1/gyms/" + gym + "/records", null, viewer.accessToken()));
        assertThat(recordFor(after, "SQUAT").get("lifter").get("username").asString()).isEqualTo(viewer.username());
        assertThat(body(call("GET", "/api/v1/users/" + holder.username() + "/lift-stats", null, viewer.accessToken()))
                .get("records").size()).isZero();
        assertThat(call("GET", "/api/v1/gyms/" + UUID.randomUUID() + "/records", null, viewer.accessToken()).statusCode())
                .isEqualTo(404);
    }

    @Test
    void lifterStatsShowBestsAndProgressAndRespectPrivateProfiles() throws Exception {
        recordBodyWeight(viewer, "80");
        log(viewer, "DEADLIFT", "200", 3);
        log(viewer, "DEADLIFT", "210", 1);
        log(viewer, "OHP", "60", 5);

        JsonNode stats = body(call("GET", "/api/v1/users/" + viewer.username() + "/lift-stats", null, viewer.accessToken()));

        assertThat(stats.get("username").asString()).isEqualTo(viewer.username());
        JsonNode deadlift = null;
        for (JsonNode best : stats.get("bests")) {
            if (best.get("liftType").asString().equals("DEADLIFT")) {
                deadlift = best;
            }
        }
        assertThat(deadlift).isNotNull();
        assertThat(deadlift.get("e1rmKg").decimalValue()).isEqualByComparingTo("220");
        assertThat(deadlift.get("weightKg").decimalValue()).isEqualByComparingTo("200");
        assertThat(deadlift.get("liftCount").asLong()).isEqualTo(2);
        assertThat(deadlift.get("tier").asString()).isEqualTo("UNVERIFIED");
        assertThat(stats.get("bests").size()).isEqualTo(2);
        assertThat(stats.get("progress").size()).as("one point per lift per day").isEqualTo(2);
        assertThat(stats.get("records").size()).isEqualTo(2);

        TestAccount stranger = signUp();
        call("PATCH", "/api/v1/users/me", Map.of("profileVisibility", "FOLLOWERS"), viewer.accessToken());
        String path = "/api/v1/users/" + viewer.username() + "/lift-stats";
        assertThat(call("GET", path, null, stranger.accessToken()).statusCode()).isEqualTo(403);
        assertThat(call("GET", path, null, viewer.accessToken()).statusCode()).isEqualTo(200);
        assertThat(call("GET", "/api/v1/users/zz_" + UUID.randomUUID().toString().substring(0, 8) + "/lift-stats", null,
                stranger.accessToken()).statusCode()).isEqualTo(404);
    }

    @Test
    void turningOffLeaderboardsHidesMeEverywhereAtOnce() throws Exception {
        recordBodyWeight(viewer, "80");
        log(viewer, "SQUAT", "150", 1);
        assertThat(usernames(board("board=SQUAT"))).containsExactly(viewer.username());

        call("PATCH", "/api/v1/users/me", Map.of("showOnLeaderboards", false), viewer.accessToken());

        JsonNode board = board("board=SQUAT");
        assertThat(board.get("rows").size()).isZero();
        assertThat(board.get("viewer").isNull()).isTrue();
        assertThat(body(call("GET", "/api/v1/gyms/" + gym + "/records", null, viewer.accessToken())).get("records").size())
                .isZero();
    }

    // --- helpers ---

    private void lift(UUID user, LiftType type, String weight, int reps, String bodyweight, int age, Division division,
            Instant at) {
        lift(user, type, weight, reps, bodyweight, age, division, UNVERIFIED, at);
    }

    private void lift(UUID user, LiftType type, String weight, int reps, String bodyweight, int age, Division division,
            VerificationStatus tier, Instant at) {
        Fixtures.lift(jdbc, user, gym, type, weight, reps, bodyweight, age, division, tier, at);
        store.refresh(new LiftChanged(user, gym, type, tier));
    }

    private void recordBodyWeight(TestAccount account, String kg) throws Exception {
        assertThat(call("POST", "/api/v1/users/me/body-weight", Map.of("weightKg", new BigDecimal(kg)),
                account.accessToken()).statusCode()).isEqualTo(201);
    }

    private JsonNode log(TestAccount account, String type, String weight, int reps) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("gymId", gym.toString());
        body.put("liftType", type);
        body.put("weightKg", new BigDecimal(weight));
        body.put("reps", reps);
        HttpResponse<String> response = call("POST", "/api/v1/lifts", body, account.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(201);
        return body(response);
    }

    private HttpResponse<String> boardResponse(String query) throws Exception {
        return call("GET", "/api/v1/gyms/" + gym + "/leaderboard?" + query, null, viewer.accessToken());
    }

    private JsonNode board(String query) throws Exception {
        HttpResponse<String> response = boardResponse(query);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private List<String> usernames(JsonNode board) {
        List<String> names = new ArrayList<>();
        board.get("rows").forEach(r -> names.add(r.get("lifter").get("username").asString()));
        return names;
    }

    private List<UUID> rowsOf(JsonNode board) {
        List<UUID> ids = new ArrayList<>();
        for (String username : usernames(board)) {
            ids.add(jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", username).query(UUID.class).single());
        }
        return ids;
    }

    private static JsonNode recordFor(JsonNode records, String liftType) {
        for (JsonNode r : records.get("records")) {
            if (r.get("liftType").asString().equals(liftType)) {
                return r;
            }
        }
        throw new AssertionError("no record for " + liftType);
    }

    private void assertField(HttpResponse<String> response, String field) {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(400);
        assertThat(body(response).get("errors").get(0).get("field").asString()).isEqualTo(field);
    }

    private static String enc(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8);
    }
}
