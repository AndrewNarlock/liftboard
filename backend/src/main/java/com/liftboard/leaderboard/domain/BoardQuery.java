package com.liftboard.leaderboard.domain;

import com.liftboard.lifts.domain.VerificationStatus;
import com.liftboard.users.domain.Division;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Which board to read: one gym, one board, one tier, and the filters (docs/PLAN.md section 5.3).
 *
 * <p>Each lifter appears once, with their best lift that matches every filter. A lift's bracket is
 * the snapshot taken when it was performed.
 *
 * @param gymId the gym
 * @param board which lift, or the total
 * @param tier the Verified or Unverified board
 * @param division only lifts performed in this division; {@code null} for every division
 * @param ageGroup only lifts performed at an age in this group; {@code null} for every age
 * @param weightClass only lifts performed at a body weight in this class; {@code null} for every
 *     weight. Requires {@code division}, because classes differ by division
 * @param since only lifts performed at or after this time; {@code null} for all time
 * @param singlesOnly only sets of one rep
 * @param viewerId the signed-in caller, or {@code null}. Lifters who hide their body stats are left
 *     out of age-group and weight-class boards, so filtering cannot reveal their bracket; the caller
 *     always sees their own lifts
 */
public record BoardQuery(UUID gymId, BoardType board, VerificationStatus tier, Division division, AgeGroup ageGroup,
        WeightClass weightClass, Instant since, boolean singlesOnly, UUID viewerId) {

    /** Checks the values. */
    public BoardQuery {
        Objects.requireNonNull(gymId, "gymId");
        Objects.requireNonNull(board, "board");
        Objects.requireNonNull(tier, "tier");
        if (weightClass != null && weightClass.division() != division) {
            throw new IllegalArgumentException("weightClass must belong to the chosen division");
        }
    }

    /**
     * Starts a query with no filters: every division, age and weight, all time, any reps.
     *
     * @param gymId the gym
     * @param board the board
     * @param tier the tier
     * @param viewerId the caller, or {@code null}
     * @return the query
     */
    public static BoardQuery unfiltered(UUID gymId, BoardType board, VerificationStatus tier, UUID viewerId) {
        return new BoardQuery(gymId, board, tier, null, null, null, null, false, viewerId);
    }

    /** @return {@code true} if the board is limited by age group or weight class */
    public boolean filtersByBracket() {
        return ageGroup != null || weightClass != null;
    }
}
