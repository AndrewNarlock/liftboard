package com.liftboard.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import org.springframework.dao.DataIntegrityViolationException;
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
    void liftersAppearOnceRankedByWeightThenRepsThenWhoLiftedFirst() throws Exception {
        TestAccount heaviest = signUp();
        TestAccount moreReps = signUp();
        TestAccount sameSetLater = signUp();
        recordBodyWeight(viewer, "80");
        recordBodyWeight(heaviest, "80");
        recordBodyWeight(moreReps, "80");
        recordBodyWeight(sameSetLater, "80");
        log(moreReps, "SQUAT", "100", 5);      // estimate 116.67, but only 100 kg on the bar
        log(heaviest, "SQUAT", "105", 1);      // the heaviest weight wins
        log(sameSetLater, "SQUAT", "100", 5);  // the same set, lifted later: after moreReps
        log(viewer, "SQUAT", "100", 4);        // the same weight with fewer reps
        log(viewer, "SQUAT", "90", 1);         // the viewer's best counts once

        JsonNode board = board("board=SQUAT");

        assertThat(usernames(board)).containsExactly(heaviest.username(), moreReps.username(),
                sameSetLater.username(), viewer.username());
        JsonNode first = board.get("rows").get(0);
        assertThat(first.get("scoreKg").decimalValue()).isEqualByComparingTo("105");
        assertThat(first.get("weightKg").decimalValue()).isEqualByComparingTo("105");
        assertThat(first.get("reps").asInt()).isEqualTo(1);
        assertThat(first.get("rank").asLong()).isEqualTo(1);
        JsonNode second = board.get("rows").get(1);
        assertThat(second.get("scoreKg").decimalValue()).as("the weight lifted, not the estimate")
                .isEqualByComparingTo("100");
        assertThat(second.get("reps").asInt()).isEqualTo(5);
        assertThat(second.get("e1rmKg").decimalValue()).isEqualByComparingTo("116.67");
        assertThat(board.get("rows").get(3).get("isViewer").asBoolean()).isTrue();
        assertThat(board.get("viewer").get("rank").asLong()).isEqualTo(4);
        assertThat(board.get("viewer").get("scoreKg").decimalValue()).isEqualByComparingTo("100");
        assertThat(board.get("viewer").get("reps").asInt()).isEqualTo(4);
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
    void theOpenDivisionIncludesEveryone() throws Exception {
        UUID man = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID woman = Fixtures.user(jdbc, Division.WOMEN, true, false);
        UUID open = Fixtures.user(jdbc, Division.OPEN, true, false);
        lift(man, LiftType.BENCH, "140", 1, "82", 30, Division.MEN, now);
        lift(woman, LiftType.BENCH, "90", 1, "63", 30, Division.WOMEN, now);
        lift(open, LiftType.BENCH, "100", 1, "80", 30, Division.OPEN, now);

        assertThat(rowsOf(board("board=BENCH"))).containsExactly(man, open, woman);
        assertThat(rowsOf(board("board=BENCH&division=OPEN"))).containsExactly(man, open, woman);
        assertThat(rowsOf(board("board=BENCH&division=MEN"))).containsExactly(man);
        assertThat(rowsOf(board("board=BENCH&division=WOMEN"))).containsExactly(woman);
        // The open classes (the men's limits) apply to everyone's body weight.
        assertThat(rowsOf(board("board=BENCH&division=OPEN&weightClass=83"))).containsExactly(man, open);
        assertThat(rowsOf(board("board=BENCH&weightClass=83"))).as("no division means open").containsExactly(man, open);
        assertThat(rowsOf(board("board=BENCH&weightClass=66"))).containsExactly(woman);
        // Each row still shows the lifter's own division and class.
        JsonNode rows = board("board=BENCH").get("rows");
        assertThat(rows.get(2).get("division").asString()).isEqualTo("WOMEN");
        assertThat(rows.get(2).get("weightClass").asString()).isEqualTo("63");
    }

    @Test
    void theDatabaseKeepsOnlyTheBigThreeAndRecordsByWeight() {
        UUID lifter = Fixtures.user(jdbc, Division.OPEN, true, false);
        assertThatThrownBy(() -> jdbc.sql("""
                INSERT INTO lifts (id, user_id, gym_id, lift_type, weight_kg, reps, e1rm_kg, bodyweight_kg_at_lift,
                                   age_at_lift, division_at_lift, performed_at, created_at)
                VALUES (gen_random_uuid(), :user, :gym, 'OHP', 60, 1, 60, 80, 30, 'OPEN', now(), now())
                """).param("user", lifter).param("gym", gym).update())
                .isInstanceOf(DataIntegrityViolationException.class);

        lift(lifter, LiftType.SQUAT, "150", 3, "80", 30, Division.OPEN, now.minus(Duration.ofDays(1)));
        lift(lifter, LiftType.SQUAT, "160", 1, "80", 30, Division.OPEN, now);
        Map<String, Object> record = jdbc.sql("SELECT best_weight_kg, best_reps FROM gym_records WHERE user_id = :u")
                .param("u", lifter).query().singleRow();
        assertThat((BigDecimal) record.get("best_weight_kg")).isEqualByComparingTo("160");
        assertThat(((Number) record.get("best_reps")).intValue()).isEqualTo(1);
    }

    @Test
    void badFiltersAreRefused() throws Exception {
        assertField(boardResponse("board=SQUAT&weightClass=nope"), "weightClass");
        assertField(boardResponse("board=SQUAT&division=WOMEN&weightClass=83"), "weightClass");
        assertThat(boardResponse("board=OHP").statusCode()).as("overhead press is no longer a board").isEqualTo(400);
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
        lift(optedOut, LiftType.BENCH, "100", 1, "80", 30, Division.MEN, now);
        lift(private1, LiftType.BENCH, "90", 1, "80", 30, Division.MEN, now);
        lift(open, LiftType.BENCH, "80", 1, "80", 30, Division.MEN, now);

        JsonNode all = board("board=BENCH");
        assertThat(rowsOf(all)).containsExactly(private1, open);
        assertThat(all.get("rows").get(0).get("ageGroup").isNull()).isTrue();
        assertThat(all.get("rows").get(0).get("weightClass").isNull()).isTrue();
        assertThat(all.get("rows").get(0).get("division").asString()).isEqualTo("MEN");
        assertThat(all.get("rows").get(1).get("ageGroup").asString()).isEqualTo("AGE_30_34");
        // Filtering by bracket would reveal a hidden bracket, so those lifters are left out.
        assertThat(rowsOf(board("board=BENCH&ageGroup=AGE_30_34"))).containsExactly(open);
        assertThat(rowsOf(board("board=BENCH&division=MEN&weightClass=83"))).containsExactly(open);
        assertThat(rowsOf(board("board=BENCH&division=MEN"))).as("division is public").containsExactly(private1, open);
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
    void theTotalBoardSumsTheHeaviestSquatBenchAndDeadlift() throws Exception {
        UUID complete = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID missingDeadlift = Fixtures.user(jdbc, Division.MEN, true, false);
        lift(complete, LiftType.SQUAT, "200", 1, "90", 30, Division.MEN, now.minus(Duration.ofDays(2)));
        // A higher estimate (221.67) but a lighter weight: the total counts the weight on the bar.
        lift(complete, LiftType.SQUAT, "190", 5, "90", 30, Division.MEN, now.minus(Duration.ofDays(1)));
        lift(complete, LiftType.BENCH, "140", 1, "90", 30, Division.MEN, now.minus(Duration.ofDays(1)));
        lift(complete, LiftType.DEADLIFT, "250", 1, "90", 30, Division.MEN, now);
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
            // Pairs of equal weights told apart by reps, so pages also break inside a weight.
            lift(user, LiftType.SQUAT, Integer.toString(200 - (i / 2) * 10), 7 - i, "80", 30, Division.OPEN, now);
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
    void beatThisFollowsTheBoardsFilters() throws Exception {
        recordBodyWeight(viewer, "80");                   // open division, 30-34, open class 83
        log(viewer, "BENCH", "100", 1);
        UUID rival = Fixtures.user(jdbc, Division.OPEN, true, false);
        UUID man = Fixtures.user(jdbc, Division.MEN, true, false);
        UUID heavy = Fixtures.user(jdbc, Division.OPEN, true, false);
        lift(rival, LiftType.BENCH, "120", 1, "82", 33, Division.OPEN, now);
        lift(man, LiftType.BENCH, "110", 3, "80", 33, Division.MEN, now);
        lift(heavy, LiftType.BENCH, "200", 1, "120", 33, Division.OPEN, now);

        // With no filters, the card ranks the viewer among everyone, like the board under it.
        JsonNode everyone = beatThis("board=BENCH");
        assertThat(everyone.get("bracket").get("division").asString()).isEqualTo("OPEN");
        assertThat(everyone.get("bracket").get("ageGroup").isNull()).isTrue();
        assertThat(everyone.get("bracket").get("mine").asBoolean()).isFalse();
        assertThat(everyone.get("leader").get("lifter").get("username").asString())
                .isEqualTo(Fixtures.username(jdbc, heavy));
        assertThat(everyone.get("you").get("rank").asLong())
                .isEqualTo(board("board=BENCH").get("viewer").get("rank").asLong()).isEqualTo(4);
        assertThat(everyone.get("youLead").asBoolean()).isFalse();
        assertThat(everyone.get("gapKg").decimalValue()).isEqualByComparingTo("100");

        // "My bracket": the viewer's division (open: everyone), age group today and class at their body weight.
        JsonNode mine = beatThis("board=BENCH&myBracket=true");
        assertThat(mine.get("bracket").get("division").asString()).isEqualTo("OPEN");
        assertThat(mine.get("bracket").get("ageGroup").asString()).isEqualTo("AGE_30_34");
        assertThat(mine.get("bracket").get("weightClass").asString()).isEqualTo("83");
        assertThat(mine.get("bracket").get("mine").asBoolean()).isTrue();
        assertThat(mine.get("leader").get("lifter").get("username").asString()).isEqualTo(Fixtures.username(jdbc, rival));
        assertThat(mine.get("you").get("rank").asLong()).isEqualTo(3);
        assertThat(mine.get("gapKg").decimalValue()).isEqualByComparingTo("20");
        assertThat(mine.get("targets").get(0).get("reps").asInt()).isEqualTo(1);
        assertThat(mine.get("targets").get(0).get("weightKg").decimalValue()).isEqualByComparingTo("120.5");
        assertThat(mine.get("targets").get(1).get("reps").asInt()).isEqualTo(2);
        assertThat(mine.get("targets").get(1).get("weightKg").decimalValue()).isEqualByComparingTo("120");
        assertThat(rowsOf(board("board=BENCH&myBracket=true"))).as("the board uses the same bracket")
                .containsExactly(rival, man, userId(viewer));

        JsonNode menOnly = beatThis("board=BENCH&division=MEN");
        assertThat(menOnly.get("leader").get("lifter").get("username").asString()).isEqualTo(Fixtures.username(jdbc, man));
        assertThat(menOnly.get("you").isNull()).isTrue();

        // The same weight for more reps takes first place in the bracket, but not on the open board.
        log(viewer, "BENCH", "120", 2);
        JsonNode leading = beatThis("board=BENCH&myBracket=true");
        assertThat(leading.get("youLead").asBoolean()).isTrue();
        assertThat(leading.get("gapKg").decimalValue()).isEqualByComparingTo("0");
        assertThat(leading.get("targets").size()).isZero();
        assertThat(beatThis("board=BENCH").get("youLead").asBoolean()).isFalse();

        JsonNode empty = beatThis("board=DEADLIFT");
        assertThat(empty.get("leader").isNull()).isTrue();
        assertThat(empty.get("youLead").asBoolean()).isFalse();
        assertField(call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?board=BENCH&weightClass=nope", null,
                viewer.accessToken()), "weightClass");
    }

    @Test
    void recordsAndRecordsHeldFollowTheBoards() throws Exception {
        TestAccount holder = signUp();
        recordBodyWeight(holder, "90");
        recordBodyWeight(viewer, "90");
        String holderLift = log(holder, "SQUAT", "180", 1).get("id").asString();
        log(viewer, "SQUAT", "170", 5);      // a higher estimate (198.33), but a lighter weight
        log(viewer, "BENCH", "120", 1);

        JsonNode records = body(call("GET", "/api/v1/gyms/" + gym + "/records", null, viewer.accessToken()));
        assertThat(records.get("records").size()).isEqualTo(2);
        assertThat(recordFor(records, "SQUAT").get("lifter").get("username").asString()).isEqualTo(holder.username());
        assertThat(recordFor(records, "SQUAT").get("tier").asString()).isEqualTo("UNVERIFIED");
        assertThat(recordFor(records, "SQUAT").get("weightKg").decimalValue()).isEqualByComparingTo("180");
        assertThat(recordFor(records, "SQUAT").get("reps").asInt()).isEqualTo(1);
        assertThat(recordFor(records, "BENCH").get("lifter").get("username").asString()).isEqualTo(viewer.username());
        assertThat(usernames(board("board=SQUAT")).getFirst()).as("same as the board's first place")
                .isEqualTo(holder.username());

        JsonNode stats = body(call("GET", "/api/v1/users/" + holder.username() + "/lift-stats", null, viewer.accessToken()));
        assertThat(stats.get("records").size()).isEqualTo(1);
        assertThat(stats.get("records").get(0).get("gymId").asString()).isEqualTo(gym.toString());
        assertThat(stats.get("records").get(0).get("gymName").asString()).startsWith("Board IT ");
        assertThat(stats.get("records").get(0).get("weightKg").decimalValue()).isEqualByComparingTo("180");
        assertThat(stats.get("records").get(0).get("reps").asInt()).isEqualTo(1);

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
        log(viewer, "DEADLIFT", "200", 3);   // a higher estimate (220), but a lighter weight
        log(viewer, "DEADLIFT", "210", 1);
        log(viewer, "BENCH", "60", 5);

        JsonNode stats = body(call("GET", "/api/v1/users/" + viewer.username() + "/lift-stats", null, viewer.accessToken()));

        assertThat(stats.get("username").asString()).isEqualTo(viewer.username());
        JsonNode deadlift = null;
        for (JsonNode best : stats.get("bests")) {
            if (best.get("liftType").asString().equals("DEADLIFT")) {
                deadlift = best;
            }
        }
        assertThat(deadlift).isNotNull();
        assertThat(deadlift.get("weightKg").decimalValue()).as("the heaviest lift").isEqualByComparingTo("210");
        assertThat(deadlift.get("reps").asInt()).isEqualTo(1);
        assertThat(deadlift.get("e1rmKg").decimalValue()).isEqualByComparingTo("210");
        assertThat(deadlift.get("liftCount").asLong()).isEqualTo(2);
        assertThat(deadlift.get("tier").asString()).isEqualTo("UNVERIFIED");
        assertThat(stats.get("bests").size()).isEqualTo(2);
        assertThat(stats.get("progress").size()).as("one point per lift per day").isEqualTo(2);
        for (JsonNode point : stats.get("progress")) {
            if (point.get("liftType").asString().equals("DEADLIFT")) {
                assertThat(point.get("bestWeightKg").decimalValue()).isEqualByComparingTo("210");
            }
        }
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

    private JsonNode beatThis(String query) throws Exception {
        HttpResponse<String> response = call("GET", "/api/v1/gyms/" + gym + "/leaderboard/beat-this?" + query, null,
                viewer.accessToken());
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return body(response);
    }

    private UUID userId(TestAccount account) {
        return jdbc.sql("SELECT id FROM users WHERE username = :u").param("u", account.username()).query(UUID.class)
                .single();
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
