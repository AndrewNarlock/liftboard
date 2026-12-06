package com.liftboard.progress.domain;

import static com.liftboard.progress.domain.Lifts.lift;
import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.progress.domain.ProgressFacts.Moment;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** Every achievement's rule at its boundary (docs/PLAN.md section 18.4). */
class AchievementRulesTest {

    private static final ProgressFacts.Social NO_SOCIAL = new ProgressFacts.Social(0, 0, 0, 0, 0);
    private static final ProgressFacts.Boards NO_BOARDS = new ProgressFacts.Boards(List.of(), Set.of(), false);

    private static List<LiftRecord> squats(int count) {
        List<LiftRecord> lifts = new ArrayList<>();
        Instant start = Instant.parse("2026-01-05T18:00:00Z");
        for (int i = 0; i < count; i++) {
            Instant at = start.plusSeconds(3_600L * i);
            lifts.add(new LiftRecord(UUID.randomUUID(), Lifts.GYM, LiftType.SQUAT, VerificationStatus.UNVERIFIED,
                    java.math.BigDecimal.valueOf(40), 5, at, at));
        }
        return lifts;
    }

    private static ProgressFacts lifts(List<LiftRecord> lifts) {
        return new ProgressFacts(new LiftHistory(lifts, ZoneOffset.UTC), NO_SOCIAL, NO_BOARDS, false);
    }

    private static Set<Achievement> earned(ProgressFacts facts) {
        Set<Achievement> earned = EnumSet.noneOf(Achievement.class);
        earned.addAll(AchievementRules.newlyEarned(facts, Set.of(), true));
        return earned;
    }

    @Test
    void theListMatchesThePlan() {
        assertThat(Achievement.values()).hasSize(59);
        assertThat(Arrays.stream(Achievement.values()).map(Achievement::key))
                .doesNotHaveDuplicates()
                .allMatch(key -> key.matches("^[a-z0-9_]{1,40}$"));
        assertThat(Arrays.stream(Achievement.values()).map(Achievement::title))
                .doesNotHaveDuplicates()
                .allMatch(title -> title.length() <= 60);
        assertThat(Achievement.CHAMPION.title()).isEqualTo("Champion");
        assertThat(Achievement.CHAMPION.premium()).isTrue();
        assertThat(Arrays.stream(Achievement.values()).filter(Achievement::premium)).hasSize(6);
        assertThat(Arrays.stream(Achievement.values()).filter(Achievement::secret)).hasSize(4);
        assertThat(Achievement.byKey("first_rep")).contains(Achievement.FIRST_REP);
        assertThat(Achievement.byKey("nope")).isEmpty();
        assertThat(Achievement.byKey(null)).isEmpty();
    }

    @Test
    void everyAchievementHasARuleWhenAllFactsAreLoaded() {
        ProgressFacts facts = lifts(squats(1));
        for (Achievement achievement : Achievement.values()) {
            assertThat(AchievementRules.goal(achievement, facts)).as(achievement.key()).isPresent();
        }
    }

    @Test
    void achievementsWhoseFactsWereNotLoadedAreLeftAlone() {
        ProgressFacts onlySocial = new ProgressFacts(null, new ProgressFacts.Social(3, 1, 0, 0, 0), null, null);

        assertThat(AchievementRules.goal(Achievement.FIRST_REP, onlySocial)).isEmpty();
        assertThat(AchievementRules.goal(Achievement.NUMBER_ONE, onlySocial)).isEmpty();
        assertThat(AchievementRules.goal(Achievement.FOUNDING_LIFTER, onlySocial)).isEmpty();
        assertThat(AchievementRules.newlyEarned(onlySocial, Set.of(), true))
                .containsExactly(Achievement.HELLO_GYM, Achievement.TRAINING_PARTNER);
    }

    @Test
    void liftCountsAtTheirBoundaries() {
        assertThat(earned(lifts(squats(9)))).contains(Achievement.FIRST_REP).doesNotContain(Achievement.WARMING_UP);
        assertThat(earned(lifts(squats(10)))).contains(Achievement.WARMING_UP).doesNotContain(Achievement.REGULAR);
        assertThat(AchievementRules.goal(Achievement.REGULAR, lifts(squats(10))))
                .contains(Goal.count(10, 50));
    }

    @Test
    void plateClubsCountTheWeightOnTheBar() {
        ProgressFacts justUnder = lifts(List.of(lift(LiftType.BENCH, "99.99", 1, "2026-12-01T18:00:00Z")));
        ProgressFacts exactly = lifts(List.of(lift(LiftType.BENCH, "100", 1, "2026-12-01T18:00:00Z")));
        ProgressFacts inPounds = lifts(List.of(lift(LiftType.BENCH, "102.06", 1, "2026-12-01T18:00:00Z")));

        assertThat(earned(justUnder)).contains(Achievement.BENCH_1_PLATE).doesNotContain(Achievement.BENCH_2_PLATES);
        assertThat(earned(exactly)).contains(Achievement.BENCH_2_PLATES).doesNotContain(Achievement.SQUAT_2_PLATES);
        assertThat(earned(inPounds)).as("225 lb").contains(Achievement.BENCH_2_PLATES);
        assertThat(AchievementRules.goal(Achievement.BENCH_3_PLATES, exactly).orElseThrow().unit())
                .isEqualTo(Goal.Unit.KG);
    }

    @Test
    void totalClubsNeedAllThreeLifts() {
        ProgressFacts thousand = lifts(List.of(
                lift(LiftType.SQUAT, "183.7", 1, "2026-12-01T18:00:00Z"),
                lift(LiftType.BENCH, "124.74", 1, "2026-12-01T18:05:00Z"),
                lift(LiftType.DEADLIFT, "145.15", 1, "2026-12-01T18:10:00Z")));
        ProgressFacts twoLifts = lifts(List.of(
                lift(LiftType.SQUAT, "250", 1, "2026-12-01T18:00:00Z"),
                lift(LiftType.DEADLIFT, "250", 1, "2026-12-01T18:10:00Z")));

        assertThat(earned(thousand)).as("405 + 275 + 320 lb").contains(Achievement.CLUB_1000, Achievement.BIG_THREE)
                .doesNotContain(Achievement.CLUB_1200);
        assertThat(earned(twoLifts)).doesNotContain(Achievement.CLUB_1000);
    }

    @Test
    void boardAchievementsComeFromFirstPlacesAndMoments() {
        UUID gymA = UUID.randomUUID();
        UUID gymB = UUID.randomUUID();
        UUID gymC = UUID.randomUUID();
        List<FirstPlace> crown = List.of(
                new FirstPlace(gymA, LiftType.SQUAT, VerificationStatus.UNVERIFIED),
                new FirstPlace(gymA, LiftType.BENCH, VerificationStatus.UNVERIFIED),
                new FirstPlace(gymA, LiftType.DEADLIFT, VerificationStatus.UNVERIFIED));
        List<FirstPlace> mixedTiers = List.of(
                new FirstPlace(gymA, LiftType.SQUAT, VerificationStatus.UNVERIFIED),
                new FirstPlace(gymA, LiftType.BENCH, VerificationStatus.VERIFIED),
                new FirstPlace(gymA, LiftType.DEADLIFT, VerificationStatus.UNVERIFIED));
        List<FirstPlace> threeGyms = List.of(
                new FirstPlace(gymA, LiftType.SQUAT, VerificationStatus.UNVERIFIED),
                new FirstPlace(gymB, LiftType.SQUAT, VerificationStatus.UNVERIFIED),
                new FirstPlace(gymC, LiftType.BENCH, VerificationStatus.UNVERIFIED));

        assertThat(earned(boards(crown, Set.of(), false)))
                .contains(Achievement.NUMBER_ONE, Achievement.PODIUM, Achievement.TRIPLE_CROWN)
                .doesNotContain(Achievement.LOCAL_LEGEND, Achievement.CHAMPION, Achievement.OVERTAKER);
        assertThat(earned(boards(mixedTiers, Set.of(), false)))
                .as("a triple crown is on one board")
                .doesNotContain(Achievement.TRIPLE_CROWN)
                .contains(Achievement.CHAMPION, Achievement.VERIFIED_PODIUM);
        assertThat(earned(boards(threeGyms, Set.of(), true)))
                .contains(Achievement.LOCAL_LEGEND, Achievement.KING_OF_THE_HILL);
        assertThat(earned(boards(List.of(), EnumSet.of(Moment.PASSED_SOMEONE, Moment.PODIUM), false)))
                .contains(Achievement.OVERTAKER, Achievement.PODIUM)
                .doesNotContain(Achievement.NUMBER_ONE, Achievement.VERIFIED_PODIUM);
    }

    private static ProgressFacts boards(List<FirstPlace> places, Set<Moment> moments, boolean longHeld) {
        return new ProgressFacts(null, null, new ProgressFacts.Boards(places, moments, longHeld), null);
    }

    @Test
    void socialAchievementsAtTheirBoundaries() {
        ProgressFacts almost = new ProgressFacts(null, new ProgressFacts.Social(0, 0, 9, 4, 24), null, null);
        ProgressFacts there = new ProgressFacts(null, new ProgressFacts.Social(1, 1, 10, 5, 25), null, null);

        assertThat(earned(almost)).containsExactly(Achievement.SPOTTER);
        assertThat(earned(there)).containsExactlyInAnyOrder(Achievement.HELLO_GYM, Achievement.TRAINING_PARTNER,
                Achievement.SPOTTER, Achievement.CREW, Achievement.FOLLOWING, Achievement.CROWD_FAVORITE);
    }

    @Test
    void premiumAchievementsNeedVerifiedLiftsAndTheSwitch() {
        List<LiftRecord> verified = List.of(
                lift(Lifts.GYM, LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z", VerificationStatus.UNVERIFIED),
                lift(Lifts.GYM, LiftType.SQUAT, "110", 3, "2026-12-02T18:00:00Z", VerificationStatus.VERIFIED));
        ProgressFacts facts = lifts(verified);

        assertThat(AchievementRules.newlyEarned(facts, Set.of(), true))
                .contains(Achievement.CAUGHT_ON_CAMERA, Achievement.VERIFIED_BEST)
                .doesNotContain(Achievement.PROOF, Achievement.VERIFIED_BIG_THREE);
        assertThat(AchievementRules.newlyEarned(facts, Set.of(), false))
                .noneMatch(Achievement::premium)
                .contains(Achievement.NEW_BEST);
        assertThat(AchievementRules.newlyEarned(lifts(squats(3)), Set.of(), true)).noneMatch(Achievement::premium);
    }

    @Test
    void alreadyEarnedAchievementsAreNotEarnedAgain() {
        assertThat(AchievementRules.newlyEarned(lifts(squats(1)), EnumSet.of(Achievement.FIRST_REP), true))
                .doesNotContain(Achievement.FIRST_REP);
    }

    @Test
    void secretsAndTheFoundingBadge() {
        ProgressFacts night = new ProgressFacts(
                new LiftHistory(List.of(lift(LiftType.SQUAT, "100", 5, "2026-12-01T22:30:00Z")), ZoneOffset.UTC),
                null, null, true);

        assertThat(earned(night)).contains(Achievement.NIGHT_OWL, Achievement.FOUNDING_LIFTER)
                .doesNotContain(Achievement.EARLY_BIRD, Achievement.NEW_YEAR);
        assertThat(earned(lifts(squats(1)))).doesNotContain(Achievement.FOUNDING_LIFTER);
    }

    @Test
    void aPlateClubShowsTheCheckWhenAVerifiedLiftReachedIt() {
        LiftHistory history = new LiftHistory(List.of(
                lift(Lifts.GYM, LiftType.BENCH, "140", 1, "2026-12-01T18:00:00Z", VerificationStatus.UNVERIFIED),
                lift(Lifts.GYM, LiftType.BENCH, "100", 3, "2026-12-02T18:00:00Z", VerificationStatus.VERIFIED)),
                ZoneOffset.UTC);

        assertThat(AchievementRules.verifiedBy(Achievement.BENCH_2_PLATES, history)).isTrue();
        assertThat(AchievementRules.verifiedBy(Achievement.BENCH_3_PLATES, history)).isFalse();
        assertThat(AchievementRules.verifiedBy(Achievement.CLUB_1000, history)).isFalse();
        assertThat(AchievementRules.verifiedBy(Achievement.FIRST_REP, history)).isFalse();
    }

    @Test
    void streakAchievements() {
        Set<Achievement> fourWeeks = earned(lifts(Arrays.stream(new String[] {
            "2026-11-02", "2026-11-04", "2026-11-09", "2026-11-11", "2026-11-16", "2026-11-18", "2026-11-23",
            "2026-11-25"}).map(d -> lift(LiftType.SQUAT, "100", 5, d + "T18:00:00Z")).collect(Collectors.toList())));

        assertThat(fourWeeks).contains(Achievement.ON_TRACK).doesNotContain(Achievement.LOCKED_IN);
    }
}
