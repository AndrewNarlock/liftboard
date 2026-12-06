package com.liftboard.progress.domain;

import static com.liftboard.progress.domain.Lifts.lift;
import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Lift and board XP within the daily limits (docs/PLAN.md section 18.3). */
class XpPlannerTest {

    private static final XpAmounts XP = XpAmounts.DEFAULTS;

    private static int sum(List<XpEntry> entries, XpSource source) {
        return entries.stream().filter(e -> e.source() == source).mapToInt(XpEntry::amount).sum();
    }

    @Test
    void theFirstFiveLiftsOfADayPayAndTheFirstGetsTheDailyBonus() {
        List<LiftRecord> lifts = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            lifts.add(lift(LiftType.SQUAT, "60", 5, "2026-12-01T18:0" + i + ":00Z"));
        }
        lifts.add(lift(LiftType.BENCH, "40", 5, "2026-12-02T18:00:00Z"));

        XpPlanner.Plan plan = XpPlanner.forLifts(new LiftHistory(lifts, ZoneOffset.UTC), List.of(), XP, false);

        assertThat(plan.reversals()).isEmpty();
        assertThat(sum(plan.grants(), XpSource.LIFT)).isEqualTo(6 * 20);
        assertThat(sum(plan.grants(), XpSource.FIRST_OF_DAY)).isEqualTo(2 * 25);
        assertThat(plan.grants()).filteredOn(e -> e.source() == XpSource.FIRST_OF_DAY)
                .extracting(XpEntry::liftId).containsExactly(lifts.get(0).id(), lifts.get(7).id());
    }

    @Test
    void runningItAgainPaysNothingMore() {
        List<LiftRecord> lifts = List.of(
                lift(LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z"),
                lift(LiftType.SQUAT, "105", 5, "2026-12-02T18:00:00Z"));
        LiftHistory history = new LiftHistory(lifts, ZoneOffset.UTC);

        XpPlanner.Plan first = XpPlanner.forLifts(history, List.of(), XP, false);
        XpPlanner.Plan second = XpPlanner.forLifts(history, first.grants(), XP, false);

        assertThat(sum(first.grants(), XpSource.PERSONAL_BEST)).isEqualTo(50);
        assertThat(second.grants()).isEmpty();
        assertThat(second.reversals()).isEmpty();
    }

    @Test
    void personalBestsPayOncePerLiftTypeADay() {
        List<LiftRecord> lifts = List.of(
                lift(LiftType.BENCH, "60", 5, "2026-12-01T18:00:00Z"),
                lift(LiftType.BENCH, "62.5", 5, "2026-12-02T18:00:00Z"),
                lift(LiftType.BENCH, "65", 5, "2026-12-02T18:10:00Z"),
                lift(LiftType.SQUAT, "80", 5, "2026-12-02T18:20:00Z"),
                lift(LiftType.SQUAT, "85", 5, "2026-12-02T18:30:00Z"));

        XpPlanner.Plan plan = XpPlanner.forLifts(new LiftHistory(lifts, ZoneOffset.UTC), List.of(), XP, false);

        assertThat(plan.grants()).filteredOn(e -> e.source() == XpSource.PERSONAL_BEST)
                .extracting(XpEntry::liftId).containsExactly(lifts.get(1).id(), lifts.get(4).id());
    }

    @Test
    void aDeletedLiftTakesItsXpBackButNotItsAchievements() {
        LiftRecord kept = lift(LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z");
        LiftRecord deleted = lift(LiftType.SQUAT, "110", 5, "2026-12-01T18:10:00Z");
        LiftHistory before = new LiftHistory(List.of(kept, deleted), ZoneOffset.UTC);
        List<XpEntry> live = new ArrayList<>(XpPlanner.forLifts(before, List.of(), XP, false).grants());
        live.add(new XpEntry(XpSource.ACHIEVEMENT, "first_rep", deleted.id(), null, 100));
        live.add(new XpEntry(XpSource.PASSED, "UNVERIFIED:" + deleted.id(), deleted.id(), LocalDate.of(2026, 12, 1), 25));

        XpPlanner.Plan plan = XpPlanner.forLifts(new LiftHistory(List.of(kept), ZoneOffset.UTC), live, XP, false);

        assertThat(plan.reversals()).extracting(XpEntry::source)
                .containsExactlyInAnyOrder(XpSource.LIFT, XpSource.PERSONAL_BEST, XpSource.PASSED);
        assertThat(plan.grants()).isEmpty();
    }

    @Test
    void deletingTheFirstLiftOfADayMovesTheBonusToTheNextOne() {
        LiftRecord first = lift(LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z");
        LiftRecord second = lift(LiftType.BENCH, "60", 5, "2026-12-01T18:10:00Z");
        List<XpEntry> live = XpPlanner.forLifts(new LiftHistory(List.of(first, second), ZoneOffset.UTC), List.of(), XP,
                false).grants();

        XpPlanner.Plan plan = XpPlanner.forLifts(new LiftHistory(List.of(second), ZoneOffset.UTC), live, XP, false);

        assertThat(plan.reversals()).extracting(XpEntry::source)
                .containsExactlyInAnyOrder(XpSource.LIFT, XpSource.FIRST_OF_DAY);
        assertThat(plan.grants()).singleElement().satisfies(e -> {
            assertThat(e.source()).isEqualTo(XpSource.FIRST_OF_DAY);
            assertThat(e.liftId()).isEqualTo(second.id());
        });
    }

    @Test
    void localDaysFollowTheTimeZone() {
        // 23:00 and 01:00 the next morning in UTC are the same evening in Chicago.
        List<LiftRecord> lifts = List.of(
                lift(LiftType.SQUAT, "100", 5, "2026-12-01T23:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-02T01:00:00Z"));

        assertThat(sum(XpPlanner.forLifts(new LiftHistory(lifts, ZoneOffset.UTC), List.of(), XP, false).grants(),
                XpSource.FIRST_OF_DAY)).isEqualTo(50);
        assertThat(sum(XpPlanner.forLifts(new LiftHistory(lifts, ZoneId.of("America/Chicago")), List.of(), XP, false)
                .grants(), XpSource.FIRST_OF_DAY)).isEqualTo(25);
    }

    @Test
    void verifiedLiftsPayOnlyWhenSwitchedOn() {
        List<LiftRecord> lifts = List.of(
                lift(Lifts.GYM, LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z", VerificationStatus.VERIFIED));
        LiftHistory history = new LiftHistory(lifts, ZoneOffset.UTC);

        assertThat(sum(XpPlanner.forLifts(history, List.of(), XP, false).grants(), XpSource.VERIFIED)).isZero();
        assertThat(sum(XpPlanner.forLifts(history, List.of(), XP, true).grants(), XpSource.VERIFIED)).isEqualTo(100);
    }

    @Test
    void boardMovesPayPassesUpToTheDailyLimitAndFirstPlaceOnceACooldown() {
        UUID lift = UUID.randomUUID();
        LocalDate day = LocalDate.of(2026, 12, 6);
        BoardMove tookFirst = new BoardMove(lift, Lifts.GYM, LiftType.SQUAT, VerificationStatus.UNVERIFIED, 2, 1L);
        BoardMove alone = new BoardMove(lift, Lifts.GYM, LiftType.SQUAT, VerificationStatus.UNVERIFIED, 0, 1L);
        BoardMove secondPlace = new BoardMove(lift, Lifts.GYM, LiftType.SQUAT, VerificationStatus.UNVERIFIED, 1, 2L);

        assertThat(XpPlanner.forBoardMove(tookFirst, day, 0, false, XP)).extracting(XpEntry::source)
                .containsExactly(XpSource.PASSED, XpSource.TOOK_FIRST);
        assertThat(XpPlanner.forBoardMove(tookFirst, day, 3, true, XP)).isEmpty();
        assertThat(XpPlanner.forBoardMove(alone, day, 0, false, XP)).as("first, but passed nobody").isEmpty();
        assertThat(XpPlanner.forBoardMove(secondPlace, day, 2, false, XP)).extracting(XpEntry::source)
                .containsExactly(XpSource.PASSED);
        assertThat(tookFirst.boardKey()).isEqualTo(Lifts.GYM + ":SQUAT:UNVERIFIED");
    }
}
