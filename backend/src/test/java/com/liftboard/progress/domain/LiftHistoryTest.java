package com.liftboard.progress.domain;

import static com.liftboard.progress.domain.Lifts.lift;
import static org.assertj.core.api.Assertions.assertThat;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** What progress works out from a lifter's lifts (docs/PLAN.md section 18). */
class LiftHistoryTest {

    private static final ZoneId CHICAGO = ZoneId.of("America/Chicago");

    @Test
    void aPersonalBestBeatsEveryEarlierLiftOfItsType() {
        LiftRecord first = lift(LiftType.BENCH, "100", 5, "2026-12-01T18:00:00Z");
        LiftRecord lighter = lift(LiftType.BENCH, "95", 8, "2026-12-02T18:00:00Z");
        LiftRecord sameFewerReps = lift(LiftType.BENCH, "100", 4, "2026-12-03T18:00:00Z");
        LiftRecord sameMoreReps = lift(LiftType.BENCH, "100", 6, "2026-12-04T18:00:00Z");
        LiftRecord heavier = lift(LiftType.BENCH, "102.5", 1, "2026-12-05T18:00:00Z");
        LiftRecord firstSquat = lift(LiftType.SQUAT, "60", 5, "2026-12-05T18:10:00Z");

        LiftHistory history = new LiftHistory(
                List.of(heavier, firstSquat, sameMoreReps, first, lighter, sameFewerReps), ZoneOffset.UTC);

        assertThat(history.isPersonalBest(first.id())).as("nothing to beat yet").isFalse();
        assertThat(history.isPersonalBest(lighter.id())).isFalse();
        assertThat(history.isPersonalBest(sameFewerReps.id())).isFalse();
        assertThat(history.isPersonalBest(sameMoreReps.id())).isTrue();
        assertThat(history.isPersonalBest(heavier.id())).isTrue();
        assertThat(history.isPersonalBest(firstSquat.id())).isFalse();
        assertThat(history.personalBestCount()).isEqualTo(2);
        assertThat(history.lifts()).first().isEqualTo(first);
    }

    @Test
    void heaviestTotalTypesAndGyms() {
        UUID otherGym = UUID.randomUUID();
        LiftHistory history = new LiftHistory(List.of(
                lift(LiftType.SQUAT, "140", 3, "2026-12-01T18:00:00Z"),
                lift(otherGym, LiftType.SQUAT, "150", 1, "2026-12-02T18:00:00Z", VerificationStatus.VERIFIED),
                lift(LiftType.BENCH, "100", 1, "2026-12-03T18:00:00Z")), ZoneOffset.UTC);

        assertThat(history.heaviest(LiftType.SQUAT, false)).isEqualByComparingTo("150");
        assertThat(history.heaviest(LiftType.SQUAT, true)).isEqualByComparingTo("150");
        assertThat(history.heaviest(LiftType.BENCH, true)).isEqualByComparingTo("0");
        assertThat(history.heaviest(LiftType.DEADLIFT, false)).isEqualByComparingTo("0");
        assertThat(history.total()).as("no deadlift yet").isEqualByComparingTo("0");
        assertThat(history.types()).containsExactlyInAnyOrder(LiftType.SQUAT, LiftType.BENCH);
        assertThat(history.verifiedTypes()).containsExactly(LiftType.SQUAT);
        assertThat(history.verifiedCount()).isEqualTo(1);
        assertThat(history.gymCount()).isEqualTo(2);

        LiftHistory withDeadlift = new LiftHistory(List.of(
                lift(LiftType.SQUAT, "150", 1, "2026-12-01T18:00:00Z"),
                lift(LiftType.BENCH, "100", 1, "2026-12-01T18:05:00Z"),
                lift(LiftType.DEADLIFT, "203.5", 1, "2026-12-01T18:10:00Z")), ZoneOffset.UTC);
        assertThat(withDeadlift.total()).isEqualByComparingTo("453.5");
    }

    @Test
    void aWeekCountsTowardAStreakWithLiftsOnTwoDifferentDays() {
        LiftHistory history = new LiftHistory(List.of(
                // Week of Nov 30: Monday and Thursday.
                lift(LiftType.SQUAT, "100", 5, "2026-11-30T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-03T18:00:00Z"),
                // Week of Dec 7: two lifts on one day only, so it breaks the run.
                lift(LiftType.SQUAT, "100", 5, "2026-12-08T18:00:00Z"),
                lift(LiftType.BENCH, "60", 5, "2026-12-08T18:30:00Z"),
                // Weeks of Dec 14, 21 and 28: three in a row.
                lift(LiftType.SQUAT, "100", 5, "2026-12-14T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-16T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-21T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-27T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-28T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-12-29T18:00:00Z")), ZoneOffset.UTC);

        assertThat(history.longestWeeklyStreak()).isEqualTo(3);
        assertThat(new LiftHistory(List.of(), ZoneOffset.UTC).longestWeeklyStreak()).isZero();
    }

    @Test
    void weeksAndDaysFollowTheLiftersTimeZone() {
        // Sunday 22:00 in Chicago is already Monday in UTC.
        LiftRecord sundayNight = lift(LiftType.SQUAT, "100", 5, "2026-12-07T04:00:00Z");
        LiftRecord saturday = lift(LiftType.SQUAT, "100", 5, "2026-12-05T18:00:00Z");

        LiftHistory chicago = new LiftHistory(List.of(saturday, sundayNight), CHICAGO);
        LiftHistory utc = new LiftHistory(List.of(saturday, sundayNight), ZoneOffset.UTC);

        assertThat(chicago.localDate(sundayNight)).isEqualTo(LocalDate.of(2026, 12, 6));
        assertThat(chicago.longestWeeklyStreak()).as("both in the week of Nov 30").isEqualTo(1);
        assertThat(utc.longestWeeklyStreak()).as("split across two weeks").isZero();
        assertThat(chicago.hasLateLift()).isTrue();
        assertThat(utc.hasLateLift()).isFalse();
    }

    @Test
    void aComebackNeedsThirtyDaysAway() {
        assertThat(new LiftHistory(List.of(
                lift(LiftType.SQUAT, "100", 5, "2026-10-01T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-10-31T17:59:59Z")), ZoneOffset.UTC).hasComeback()).isFalse();
        assertThat(new LiftHistory(List.of(
                lift(LiftType.SQUAT, "100", 5, "2026-10-01T18:00:00Z"),
                lift(LiftType.SQUAT, "100", 5, "2026-10-31T18:00:00Z")), ZoneOffset.UTC).hasComeback()).isTrue();
    }

    @Test
    void timeOfDaySecretsUseLocalTime() {
        LiftHistory early = new LiftHistory(List.of(lift(LiftType.SQUAT, "100", 5, "2026-12-01T11:59:00Z")), CHICAGO);
        LiftHistory notEarly = new LiftHistory(List.of(lift(LiftType.SQUAT, "100", 5, "2026-12-01T12:00:00Z")), CHICAGO);
        LiftHistory newYear = new LiftHistory(List.of(lift(LiftType.SQUAT, "100", 5, "2027-01-02T03:00:00Z")), CHICAGO);

        assertThat(early.hasEarlyLift()).isTrue();
        assertThat(notEarly.hasEarlyLift()).isFalse();
        assertThat(newYear.hasNewYearLift()).as("Jan 1, 9 p.m. in Chicago").isTrue();
        assertThat(new LiftHistory(newYear.lifts(), ZoneOffset.UTC).hasNewYearLift()).isFalse();
    }

    @Test
    void theNewestLiftIsTheLastOneSaved() {
        LiftRecord older = lift(LiftType.SQUAT, "100", 5, "2026-12-01T18:00:00Z");
        LiftRecord newer = lift(LiftType.BENCH, "60", 5, "2026-12-02T18:00:00Z");

        assertThat(new LiftHistory(List.of(newer, older), ZoneOffset.UTC).newest()).contains(newer);
        assertThat(new LiftHistory(List.of(), ZoneOffset.UTC).newest()).isEmpty();
    }
}
