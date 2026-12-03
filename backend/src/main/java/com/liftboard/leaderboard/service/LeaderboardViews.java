package com.liftboard.leaderboard.service;

import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BeatThis.Target;
import com.liftboard.leaderboard.domain.BoardEntry.TotalParts;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.TimeRange;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ProgressPoint;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * What the leaderboard services return. Plain values with signed avatar URLs instead of storage
 * keys, and no user ids: lifters are identified by username, as everywhere else in the API.
 */
public final class LeaderboardViews {

    private LeaderboardViews() {
    }

    /**
     * Which board page to read, as the caller asked for it. Checked by {@link LeaderboardService}.
     *
     * @param gymId the gym
     * @param board the board
     * @param tier the tier
     * @param division only men or only women; {@code OPEN} or {@code null} for everyone
     * @param ageGroup only this age group, or {@code null} for all
     * @param weightClass only this weight class code of {@code division} (the open classes when it
     *     is {@code null}), or {@code null} for all
     * @param myBracket use the caller's own division, age group today and weight class at their latest
     *     body weight in place of {@code division}, {@code ageGroup} and {@code weightClass}
     * @param range how far back
     * @param singlesOnly only one-rep sets
     * @param cursor where the previous page ended, or {@code null}
     * @param limit rows per page, or {@code null} for the default
     */
    public record BoardRequest(UUID gymId, BoardType board, VerificationStatus tier, Division division,
            AgeGroup ageGroup, String weightClass, boolean myBracket, TimeRange range, boolean singlesOnly,
            String cursor, Integer limit) {
    }

    /**
     * A lifter as boards show them.
     *
     * @param username the username
     * @param displayName the display name, or {@code null}
     * @param avatarUrl a signed avatar URL, or {@code null}
     * @param canOpenProfile {@code false} when the viewer and this lifter are in a block, either way:
     *     the row stays so the board and "Beat this" stay honest, but the profile cannot be opened
     *     (docs/adr/0012). Deliberately neutral, so nobody learns they were blocked
     */
    public record Lifter(String username, String displayName, String avatarUrl, boolean canOpenProfile) {
    }

    /**
     * Where a lift put its lifter on the gym's all-time board, for a record post.
     *
     * @param oldRank the lifter's rank without this lift, or {@code null} if it was their first there
     *     or they are hidden from boards
     * @param newRank the lifter's rank with it, or {@code null} if they are hidden from boards
     */
    public record RankChange(Integer oldRank, Integer newRank) {
    }

    /**
     * One board row.
     *
     * @param rank 1 for first place
     * @param lifter who
     * @param scoreKg the weight lifted, or the sum of three for the total
     * @param weightKg the weight lifted; {@code null} on the total board
     * @param reps the reps; {@code null} on the total board
     * @param e1rmKg the estimated one-rep max, for interest only; {@code null} on the total board
     * @param parts the lifts behind a total; {@code null} otherwise
     * @param ageGroup the age group at the time, or {@code null} when the lifter hides it
     * @param weightClass the weight class at the time, or {@code null} when the lifter hides it
     * @param division the division at the time
     * @param achievedAt when it was lifted
     * @param liftId the lift; {@code null} on the total board
     * @param isViewer {@code true} for the caller's own row
     */
    public record BoardRow(long rank, Lifter lifter, BigDecimal scoreKg, BigDecimal weightKg, Integer reps,
            BigDecimal e1rmKg, TotalParts parts, AgeGroup ageGroup, WeightClass weightClass, Division division, Instant achievedAt,
            UUID liftId, boolean isViewer) {
    }

    /**
     * A page of a board.
     *
     * @param board the board
     * @param tier the tier
     * @param rows best first
     * @param nextCursor where the next page starts, or {@code null}
     * @param viewer the caller's own row with its rank, or {@code null} if they are not on this board
     */
    public record BoardView(BoardType board, VerificationStatus tier, List<BoardRow> rows, String nextCursor,
            BoardRow viewer) {

        /** Copies the list. */
        public BoardView {
            rows = List.copyOf(rows);
        }
    }

    /**
     * The bracket filters a board was read with, after "my bracket" was worked out.
     *
     * @param division {@code MEN} or {@code WOMEN}, or {@code OPEN} for everyone
     * @param ageGroup the age group, or {@code null} for every age
     * @param weightClass the weight class, or {@code null} for every weight (also when "my bracket"
     *     was asked for and the caller has no body weight recorded)
     * @param mine {@code true} when these are the caller's own bracket
     */
    public record Bracket(Division division, AgeGroup ageGroup, WeightClass weightClass, boolean mine) {
    }

    /**
     * The "Beat this" card, for the board the caller is looking at, with the same filters.
     *
     * @param board the board
     * @param bracket the bracket filters the card used
     * @param leader the best lifter on the board other than the caller, or {@code null}
     * @param you the caller's own row, or {@code null}
     * @param youLead whether the caller is first
     * @param gapKg how far behind (or, when leading, how far ahead) the caller is; {@code null} if
     *     nobody else is on the board
     * @param targets sets that would take first place
     */
    public record BeatThisView(BoardType board, Bracket bracket, BoardRow leader, BoardRow you, boolean youLead,
            BigDecimal gapKg, List<Target> targets) {

        /** Copies the list. */
        public BeatThisView {
            targets = List.copyOf(targets);
        }
    }

    /**
     * First place for one lift at a gym.
     *
     * @param liftType the lift
     * @param tier the board the record is from
     * @param lifter who holds it
     * @param e1rmKg the record lift's estimated one-rep max, for interest only
     * @param weightKg the weight lifted
     * @param reps the reps
     * @param achievedAt when
     */
    public record GymRecord(LiftType liftType, VerificationStatus tier, Lifter lifter, BigDecimal e1rmKg,
            BigDecimal weightKg, int reps, Instant achievedAt) {
    }

    /**
     * A gym record a lifter holds.
     *
     * @param gymId the gym
     * @param gymName its name
     * @param liftType the lift
     * @param tier the board
     * @param weightKg the record: the weight lifted
     * @param reps the reps
     * @param achievedAt when
     */
    public record HeldRecordView(UUID gymId, String gymName, LiftType liftType, VerificationStatus tier,
            BigDecimal weightKg, int reps, Instant achievedAt) {
    }

    /**
     * A best lift with the name of its gym.
     *
     * @param best the best
     * @param gymName where it was lifted
     */
    public record BestView(LiftBest best, String gymName) {
    }

    /**
     * A lifter's stats as their profile shows them.
     *
     * @param username whose
     * @param bests the best of each lift on each board
     * @param progress daily bests over the last year
     * @param records gym records the lifter holds
     */
    public record LifterStats(String username, List<BestView> bests, List<ProgressPoint> progress,
            List<HeldRecordView> records) {

        /** Copies the lists. */
        public LifterStats {
            bests = List.copyOf(bests);
            progress = List.copyOf(progress);
            records = List.copyOf(records);
        }
    }

    /**
     * The choices the app offers in board filters.
     *
     * @param ageGroups every age group
     * @param weightClasses each division's weight classes
     * @param verifiedBoardEnabled whether to show the Verified tab
     */
    public record BoardOptions(List<AgeGroup> ageGroups, Map<Division, List<WeightClass>> weightClasses,
            boolean verifiedBoardEnabled) {
    }
}
