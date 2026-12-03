package com.liftboard.leaderboard.api;

import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.BeatThis.Target;
import com.liftboard.leaderboard.domain.BoardType;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.leaderboard.service.LeaderboardViews.BeatThisView;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardRow;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardView;
import com.liftboard.leaderboard.service.LeaderboardViews.Bracket;
import com.liftboard.leaderboard.service.LeaderboardViews.GymRecord;
import com.liftboard.leaderboard.service.LeaderboardViews.Lifter;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response bodies for boards, the "Beat this" card and gym records. None of them carries a user id,
 * a birth date, an age or a body weight: only age groups and weight classes.
 */
public final class BoardResponses {

    private BoardResponses() {
    }

    /**
     * A lifter on a board.
     *
     * @param username the username, which opens their profile
     * @param displayName the display name
     * @param avatarUrl a short-lived signed URL of the avatar; may be relative to the API base URL
     * @param canOpenProfile whether the app should let the caller open this lifter's profile; false
     *     when the profile would not open for the caller (the row stays, so the board is complete)
     */
    @Schema(name = "Lifter")
    public record LifterResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            String displayName,
            String avatarUrl,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean canOpenProfile) {

        static LifterResponse from(Lifter l) {
            return new LifterResponse(l.username(), l.displayName(), l.avatarUrl(), l.canOpenProfile());
        }
    }

    /**
     * One row of a board.
     *
     * @param rank 1 for first place; equal weights go to more reps, then to whoever lifted first
     * @param lifter who
     * @param scoreKg the ranking score: the weight lifted, or the sum of three on the total board
     * @param weightKg the weight lifted; absent on the total board
     * @param reps the reps; absent on the total board
     * @param e1rmKg the estimated one-rep max, for interest only; absent on the total board
     * @param squatKg on the total board, the squat part
     * @param benchKg on the total board, the bench part
     * @param deadliftKg on the total board, the deadlift part
     * @param ageGroup the lifter's age group when they lifted; absent if they hide body stats
     * @param weightClass the lifter's weight class code when they lifted; absent if they hide body stats
     * @param division the lifter's division when they lifted
     * @param achievedAt when it was lifted
     * @param liftId the lift; absent on the total board
     * @param isViewer whether this is the caller's own row
     */
    @Schema(name = "BoardRow")
    public record BoardRowResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long rank,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LifterResponse lifter,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal scoreKg,
            BigDecimal weightKg,
            Integer reps,
            BigDecimal e1rmKg,
            BigDecimal squatKg,
            BigDecimal benchKg,
            BigDecimal deadliftKg,
            AgeGroup ageGroup,
            @Schema(example = "83") String weightClass,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Division division,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant achievedAt,
            UUID liftId,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean isViewer) {

        static BoardRowResponse from(BoardRow r) {
            return r == null ? null : new BoardRowResponse(r.rank(), LifterResponse.from(r.lifter()), r.scoreKg(),
                    r.weightKg(), r.reps(), r.e1rmKg(), r.parts() == null ? null : r.parts().squatKg(),
                    r.parts() == null ? null : r.parts().benchKg(), r.parts() == null ? null : r.parts().deadliftKg(),
                    r.ageGroup(), r.weightClass() == null ? null : r.weightClass().code(), r.division(),
                    r.achievedAt(), r.liftId(), r.isViewer());
        }
    }

    /**
     * A page of a gym's board.
     *
     * @param board which board
     * @param tier Verified or Unverified
     * @param rows best first
     * @param nextCursor pass as {@code cursor} for the next page; absent on the last page
     * @param viewer the caller's own row with its rank; absent if they are not on this board
     */
    @Schema(name = "Board")
    public record BoardResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BoardType board,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus tier,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<BoardRowResponse> rows,
            String nextCursor,
            BoardRowResponse viewer) {

        static BoardResponse from(BoardView v) {
            return new BoardResponse(v.board(), v.tier(), v.rows().stream().map(BoardRowResponse::from).toList(),
                    v.nextCursor(), BoardRowResponse.from(v.viewer()));
        }
    }

    /**
     * The bracket filters a card used.
     *
     * @param division {@code MEN} or {@code WOMEN}, or {@code OPEN} for everyone
     * @param ageGroup the age group; absent for every age
     * @param weightClass the weight class code; absent for every weight (also for "my bracket" when
     *     the caller has no body weight recorded)
     * @param mine whether these are the caller's own bracket ({@code myBracket})
     */
    @Schema(name = "Bracket")
    public record BracketResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Division division,
            AgeGroup ageGroup,
            String weightClass,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean mine) {

        static BracketResponse from(Bracket b) {
            WeightClass c = b.weightClass();
            return new BracketResponse(b.division(), b.ageGroup(), c == null ? null : c.code(), b.mine());
        }
    }

    /**
     * A set that would take first place.
     *
     * @param reps for this many reps
     * @param weightKg lift at least this much
     */
    @Schema(name = "BeatThisTarget")
    public record TargetResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg) {

        static TargetResponse from(Target t) {
            return new TargetResponse(t.reps(), t.weightKg());
        }
    }

    /**
     * Where the caller stands on a board, with its filters, and what they need to take first place.
     *
     * @param board which board
     * @param bracket the bracket filters used
     * @param leader the best lifter on the board other than the caller; absent if nobody else is there
     * @param you the caller's own row; absent if they have no lift on the board
     * @param youLead whether the caller is in first place
     * @param gapKg behind: how far the caller's weight is below the leader's; leading: the margin
     *     over second place; absent if nobody else is on the board
     * @param targets when behind on a single-lift board, sets that would take first place
     */
    @Schema(name = "BeatThis")
    public record BeatThisResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BoardType board,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BracketResponse bracket,
            BoardRowResponse leader,
            BoardRowResponse you,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean youLead,
            BigDecimal gapKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<TargetResponse> targets) {

        static BeatThisResponse from(BeatThisView v) {
            return new BeatThisResponse(v.board(), BracketResponse.from(v.bracket()), BoardRowResponse.from(v.leader()),
                    BoardRowResponse.from(v.you()), v.youLead(), v.gapKg(),
                    v.targets().stream().map(TargetResponse::from).toList());
        }
    }

    /**
     * First place for one lift at a gym.
     *
     * @param liftType the lift
     * @param tier the board the record is from; Unverified records are labeled as such in the app
     * @param lifter who holds it
     * @param e1rmKg the record lift's estimated one-rep max, for interest only
     * @param weightKg the record: the weight lifted
     * @param reps the reps
     * @param achievedAt when
     */
    @Schema(name = "GymRecord")
    public record GymRecordResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus tier,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LifterResponse lifter,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal e1rmKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant achievedAt) {

        static GymRecordResponse from(GymRecord r) {
            return new GymRecordResponse(r.liftType(), r.tier(), LifterResponse.from(r.lifter()), r.e1rmKg(),
                    r.weightKg(), r.reps(), r.achievedAt());
        }
    }

    /**
     * A gym's record holders.
     *
     * @param records at most one per lift
     */
    @Schema(name = "GymRecords")
    public record GymRecordsResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<GymRecordResponse> records) {

        static GymRecordsResponse from(List<GymRecord> records) {
            return new GymRecordsResponse(records.stream().map(GymRecordResponse::from).toList());
        }
    }
}
