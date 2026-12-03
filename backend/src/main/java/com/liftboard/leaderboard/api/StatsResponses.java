package com.liftboard.leaderboard.api;

import com.liftboard.leaderboard.domain.AgeGroup;
import com.liftboard.leaderboard.domain.WeightClass;
import com.liftboard.leaderboard.service.LeaderboardViews.BestView;
import com.liftboard.leaderboard.service.LeaderboardViews.BoardOptions;
import com.liftboard.leaderboard.service.LeaderboardViews.HeldRecordView;
import com.liftboard.leaderboard.service.LeaderboardViews.LifterStats;
import com.liftboard.lifts.domain.LiftBest;
import com.liftboard.lifts.domain.LiftType;
import com.liftboard.lifts.domain.ProgressPoint;
import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Response bodies for lifter stats and board filter options. */
public final class StatsResponses {

    private StatsResponses() {
    }

    /**
     * A lifter's best of one lift on one board.
     *
     * @param liftType the lift
     * @param tier the board
     * @param e1rmKg that lift's estimated one-rep max, for interest only
     * @param weightKg the best: the heaviest weight lifted (equal weights: the most reps)
     * @param reps its reps
     * @param gymId where
     * @param gymName the gym's name
     * @param performedAt when
     * @param liftCount how many lifts of this type the lifter has logged
     */
    @Schema(name = "LiftBest")
    public record LiftBestResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus tier,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal e1rmKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID gymId,
            String gymName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant performedAt,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) long liftCount) {

        static LiftBestResponse from(BestView v) {
            LiftBest b = v.best();
            return new LiftBestResponse(b.liftType(), b.tier(), b.e1rmKg(), b.weightKg(), b.reps(), b.gymId(),
                    v.gymName(), b.performedAt(), b.liftCount());
        }
    }

    /**
     * One point of a progress chart.
     *
     * @param liftType the lift
     * @param day the day (UTC)
     * @param bestWeightKg that day's heaviest weight
     */
    @Schema(name = "ProgressPoint")
    public record ProgressPointResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LocalDate day,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal bestWeightKg) {

        static ProgressPointResponse from(ProgressPoint p) {
            return new ProgressPointResponse(p.liftType(), p.day(), p.bestWeightKg());
        }
    }

    /**
     * A gym record the lifter holds.
     *
     * @param gymId the gym
     * @param gymName its name
     * @param liftType the lift
     * @param tier the board
     * @param weightKg the record: the weight lifted
     * @param reps the reps
     * @param achievedAt when
     */
    @Schema(name = "HeldRecord")
    public record HeldRecordResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) UUID gymId,
            String gymName,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) LiftType liftType,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) VerificationStatus tier,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) BigDecimal weightKg,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) int reps,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant achievedAt) {

        static HeldRecordResponse from(HeldRecordView r) {
            return new HeldRecordResponse(r.gymId(), r.gymName(), r.liftType(), r.tier(), r.weightKg(), r.reps(),
                    r.achievedAt());
        }
    }

    /**
     * A lifter's stats.
     *
     * @param username whose
     * @param bests the best of each lift on each board
     * @param progress the best of each lift per day over the last year, oldest first
     * @param records the gym records they hold
     */
    @Schema(name = "LifterStats")
    public record LifterStatsResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String username,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<LiftBestResponse> bests,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<ProgressPointResponse> progress,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<HeldRecordResponse> records) {

        static LifterStatsResponse from(LifterStats s) {
            return new LifterStatsResponse(s.username(), s.bests().stream().map(LiftBestResponse::from).toList(),
                    s.progress().stream().map(ProgressPointResponse::from).toList(),
                    s.records().stream().map(HeldRecordResponse::from).toList());
        }
    }

    /**
     * An age group the app can filter by.
     *
     * @param value the value to send as {@code ageGroup}
     * @param label how to show it, for example {@code 25-29}
     */
    @Schema(name = "AgeGroupOption")
    public record AgeGroupOption(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) AgeGroup value,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label) {
    }

    /**
     * A weight class the app can filter by.
     *
     * @param code the value to send as {@code weightClass}, for example {@code 83} or {@code 120+}
     * @param label how to show it, for example {@code 83 kg}
     */
    @Schema(name = "WeightClassOption")
    public record WeightClassOption(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String code,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String label) {

        static WeightClassOption from(WeightClass c) {
            return new WeightClassOption(c.code(), c.label());
        }
    }

    /**
     * One division's weight classes.
     *
     * @param division the division
     * @param weightClasses lightest first
     */
    @Schema(name = "DivisionWeightClasses")
    public record DivisionWeightClasses(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Division division,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<WeightClassOption> weightClasses) {
    }

    /**
     * The choices for board filters.
     *
     * @param ageGroups every age group, youngest first
     * @param divisions each division's weight classes
     * @param verifiedBoardEnabled whether the Verified board is available; the app hides its tab when not
     */
    @Schema(name = "BoardOptions")
    public record BoardOptionsResponse(
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<AgeGroupOption> ageGroups,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) List<DivisionWeightClasses> divisions,
            @Schema(requiredMode = Schema.RequiredMode.REQUIRED) boolean verifiedBoardEnabled) {

        static BoardOptionsResponse from(BoardOptions o) {
            return new BoardOptionsResponse(
                    o.ageGroups().stream().map(g -> new AgeGroupOption(g, g.label())).toList(),
                    o.weightClasses().entrySet().stream()
                            .map(e -> new DivisionWeightClasses(e.getKey(),
                                    e.getValue().stream().map(WeightClassOption::from).toList()))
                            .toList(),
                    o.verifiedBoardEnabled());
        }
    }
}
