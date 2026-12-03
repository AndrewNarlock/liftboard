package com.liftboard.leaderboard.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.Strength;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Board types, time ranges, queries, cursors and the "Beat this" card. */
class BoardRulesTest {

    private static final UUID GYM = UUID.randomUUID();

    @Test
    void theTotalIsSquatBenchAndDeadlift() {
        assertThat(BoardType.TOTAL.isTotal()).isTrue();
        assertThat(BoardType.TOTAL.lifts()).containsExactly(LiftType.SQUAT, LiftType.BENCH, LiftType.DEADLIFT);
        for (LiftType lift : LiftType.values()) {
            BoardType board = BoardType.of(lift);
            assertThat(board.isTotal()).isFalse();
            assertThat(board.lifts()).containsExactly(lift);
        }
    }

    @Test
    void timeRangesStartAtTheUtcCalendarPeriod() {
        Instant now = Instant.parse("2026-11-27T23:59:00Z");
        assertThat(TimeRange.ALL_TIME.since(now)).isEmpty();
        assertThat(TimeRange.THIS_YEAR.since(now)).contains(Instant.parse("2026-01-01T00:00:00Z"));
        assertThat(TimeRange.THIS_MONTH.since(now)).contains(Instant.parse("2026-11-01T00:00:00Z"));
        assertThat(TimeRange.THIS_MONTH.since(Instant.parse("2026-12-01T00:00:00Z")))
                .contains(Instant.parse("2026-12-01T00:00:00Z"));
    }

    @Test
    void aWeightClassFilterNeedsItsOwnDivision() {
        WeightClass men83 = Brackets.weightClass(Division.MEN, "83").orElseThrow();
        assertThat(new BoardQuery(GYM, BoardType.SQUAT, VerificationStatus.UNVERIFIED, Division.MEN, null, men83, null,
                false, null).filtersByBracket()).isTrue();
        assertThatThrownBy(() -> new BoardQuery(GYM, BoardType.SQUAT, VerificationStatus.UNVERIFIED, null, null, men83,
                null, false, null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BoardQuery(GYM, BoardType.SQUAT, VerificationStatus.UNVERIFIED, Division.WOMEN, null,
                men83, null, false, null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void onlyAgeAndWeightCountAsBracketFilters() {
        assertThat(BoardQuery.unfiltered(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, null).filtersByBracket())
                .isFalse();
        assertThat(new BoardQuery(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, Division.OPEN, null, null,
                Instant.now(), true, null).filtersByBracket()).isFalse();
        assertThat(new BoardQuery(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, null, AgeGroup.AGE_30_34, null,
                null, false, null).filtersByBracket()).isTrue();
    }

    @Test
    void theOpenDivisionIncludesEveryone() {
        assertThat(new BoardQuery(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, Division.OPEN, null, null,
                null, false, null).onlyDivision()).isNull();
        assertThat(BoardQuery.unfiltered(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, null).onlyDivision()).isNull();
        assertThat(new BoardQuery(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, Division.MEN, null, null,
                null, false, null).onlyDivision()).isEqualTo(Division.MEN);
        assertThat(new BoardQuery(GYM, BoardType.BENCH, VerificationStatus.UNVERIFIED, Division.WOMEN, null, null,
                null, false, null).onlyDivision()).isEqualTo(Division.WOMEN);
    }

    @Test
    void boardCursorsRoundTripAndRejectTampering() {
        UUID user = UUID.randomUUID();
        BoardCursor cursor = new BoardCursor(new BigDecimal("163.33"), 3, Instant.parse("2026-11-27T10:00:00.123456789Z"),
                user);
        BoardCursor back = BoardCursor.decode(cursor.encode());

        assertThat(back.scoreKg()).isEqualByComparingTo("163.33");
        assertThat(back.reps()).isEqualTo(3);
        assertThat(back.achievedAt()).isEqualTo(Instant.parse("2026-11-27T10:00:00.123456Z"));
        assertThat(back.userId()).isEqualTo(user);
        assertThat(cursor.encode()).doesNotContain("=").doesNotContain("+").doesNotContain("/");
        for (String bad : new String[] {"", "abc", "x".repeat(201), encode("l2|1|1|2|" + user),
                encode("b1|1|2|" + user), encode("b2|-1|1|2|" + user), encode("b2|1.234|1|2|" + user),
                encode("b2|1|x|2|" + user), encode("b2|1|-1|2|" + user), encode("b2|1|101|2|" + user),
                encode("b2|1|1|x|" + user), encode("b2|1|1|2|not-a-uuid"), encode("b2|999999999|1|2|" + user)}) {
            assertThatThrownBy(() -> BoardCursor.decode(bad)).as(bad).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void beatThisWithNobodyElseOnTheBoard() {
        assertThat(BeatThis.of(BoardType.SQUAT, null, null).youLead()).isFalse();
        BeatThis alone = BeatThis.of(BoardType.SQUAT, null, entry(1, "150", 1));
        assertThat(alone.youLead()).isTrue();
        assertThat(alone.gapKg()).isNull();
        assertThat(alone.targets()).isEmpty();
    }

    @Test
    void beatThisWhenBehindOffersMoreWeightOrOneMoreRep() {
        BeatThis card = BeatThis.of(BoardType.SQUAT, entry(1, "180.00", 2), entry(2, "170.50", 5));

        assertThat(card.youLead()).isFalse();
        assertThat(card.gapKg()).isEqualByComparingTo("9.50");
        assertThat(card.targets()).extracting(BeatThis.Target::reps).containsExactly(1, 3);
        assertThat(card.targets().get(0).weightKg()).isEqualByComparingTo("180.5");
        assertThat(card.targets().get(1).weightKg()).isEqualByComparingTo("180.00");
    }

    @Test
    void beatThisOffersNoExtraRepPastTheRepLimit() {
        BeatThis card = BeatThis.of(BoardType.BENCH, entry(1, "100", Strength.MAX_REPS), null);
        assertThat(card.gapKg()).isEqualByComparingTo("100");
        assertThat(card.targets()).extracting(BeatThis.Target::reps).containsExactly(1);
        assertThat(card.targets().getFirst().weightKg()).isEqualByComparingTo("100.5");
    }

    @Test
    void beatThisWhenLeadingGivesTheMargin() {
        BeatThis card = BeatThis.of(BoardType.DEADLIFT, entry(2, "200", 1), entry(1, "212.5", 1));
        assertThat(card.youLead()).isTrue();
        assertThat(card.gapKg()).isEqualByComparingTo("12.5");
        assertThat(card.targets()).isEmpty();
    }

    @Test
    void theTotalBoardHasNoRepTargets() {
        BeatThis card = BeatThis.of(BoardType.TOTAL, entry(1, "500", null), entry(2, "450", null));
        assertThat(card.gapKg()).isEqualByComparingTo("50");
        assertThat(card.targets()).isEmpty();
    }

    @Test
    void entriesNeedTheirRequiredValues() {
        assertThatThrownBy(() -> new BoardEntry(1, UUID.randomUUID(), "x", null, null, null, null, null, null, null,
                null, null, Division.MEN, Instant.now(), null)).isInstanceOf(NullPointerException.class);
        BoardEntry e = entry(3, "99", 4);
        assertThat(e.cursor().scoreKg()).isEqualByComparingTo("99");
        assertThat(e.cursor().reps()).isEqualTo(4);
        assertThat(e.cursor().userId()).isEqualTo(e.userId());
        assertThat(entry(1, "500", null).cursor().reps()).as("totals do not break ties by reps").isZero();
    }

    private static BoardEntry entry(long rank, String score, Integer reps) {
        return new BoardEntry(rank, UUID.randomUUID(), "lifter" + rank, null, null, new BigDecimal(score),
                reps == null ? null : new BigDecimal(score), reps, null, null, null, null, Division.OPEN,
                Instant.parse("2026-11-01T00:00:00Z"), null);
    }

    private static String encode(String raw) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
    }
}
