package com.liftboard.leaderboard.domain;

import com.liftboard.users.domain.Division;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One row of a board: a lifter's best that matches the board's filters.
 *
 * <p>Holds no private values: the lifter's age and body weight at the time have already been turned
 * into an age group and a weight class, and both are {@code null} when the lifter hides their body
 * stats (unless the row is the viewer's own).
 *
 * @param rank 1 for first place; equal weights go to more reps, then to whoever lifted it first
 * @param userId the lifter
 * @param username the lifter's username
 * @param displayName the lifter's display name, or {@code null}
 * @param avatarKey the avatar's storage key, or {@code null}
 * @param scoreKg the ranking score: the weight lifted, or the sum of three for the total (docs/adr/0020)
 * @param weightKg the weight lifted; {@code null} on the total board
 * @param reps the reps; {@code null} on the total board
 * @param e1rmKg the lift's estimated one-rep max, shown for interest only; {@code null} on the total board
 * @param parts the three lifts behind a total; {@code null} on single-lift boards
 * @param ageGroup the lifter's age group at the time, or {@code null} when hidden
 * @param weightClass the lifter's weight class at the time, or {@code null} when hidden
 * @param division the lifter's division at the time
 * @param achievedAt when the lift was performed (for a total, when its last part was)
 * @param liftId the lift; {@code null} on the total board
 */
public record BoardEntry(long rank, UUID userId, String username, String displayName, String avatarKey,
        BigDecimal scoreKg, BigDecimal weightKg, Integer reps, BigDecimal e1rmKg, TotalParts parts,
        AgeGroup ageGroup, WeightClass weightClass, Division division, Instant achievedAt, UUID liftId) {

    /** Checks the required values. */
    public BoardEntry {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(username, "username");
        Objects.requireNonNull(scoreKg, "scoreKg");
        Objects.requireNonNull(division, "division");
        Objects.requireNonNull(achievedAt, "achievedAt");
    }

    /** @return the position this entry ends at, for continuing to the next page */
    public BoardCursor cursor() {
        return new BoardCursor(scoreKg, reps == null ? 0 : reps, achievedAt, userId);
    }

    /**
     * The best squat, bench and deadlift that make up a total.
     *
     * @param squatKg the heaviest squat
     * @param benchKg the heaviest bench press
     * @param deadliftKg the heaviest deadlift
     */
    public record TotalParts(BigDecimal squatKg, BigDecimal benchKg, BigDecimal deadliftKg) {
    }
}
