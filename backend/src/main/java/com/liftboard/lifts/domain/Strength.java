package com.liftboard.lifts.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Strength math as pure functions (docs/PLAN.md section 6.3): no database, no framework, so it can
 * be tested exhaustively.
 */
public final class Strength {

    /** Fewest reps in a ranked set. */
    public static final int MIN_REPS = 1;
    /** Most reps in a ranked set. Estimates get unreliable beyond 10. */
    public static final int MAX_REPS = 10;

    private static final BigDecimal THIRTY = BigDecimal.valueOf(30);

    private Strength() {
    }

    /**
     * Estimates a one-rep max with the Epley formula: weight × (1 + reps / 30). A single rep is the
     * lifted weight itself.
     *
     * @param weightKg the weight lifted, positive
     * @param reps the reps done, 1 to 10
     * @return the estimate in kilograms, 2 decimals
     * @throws IllegalArgumentException if reps or weight are out of range
     */
    public static BigDecimal estimateOneRepMax(BigDecimal weightKg, int reps) {
        Objects.requireNonNull(weightKg, "weightKg");
        if (reps < MIN_REPS || reps > MAX_REPS) {
            throw new IllegalArgumentException("reps must be " + MIN_REPS + "-" + MAX_REPS);
        }
        if (weightKg.signum() <= 0) {
            throw new IllegalArgumentException("weightKg must be positive");
        }
        if (reps == 1) {
            return weightKg.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal factor = BigDecimal.ONE.add(BigDecimal.valueOf(reps).divide(THIRTY, 4, RoundingMode.HALF_UP));
        return weightKg.multiply(factor).setScale(2, RoundingMode.HALF_UP);
    }

    /**
     * Finds the lightest weight, in whole steps, whose estimate beats a target. Used for the
     * "Beat this" card: the number a lifter needs for a given number of reps to take first place.
     *
     * @param targetE1rmKg the estimate to beat (strictly)
     * @param reps the reps the lifter plans, 1 to 10
     * @param stepKg the smallest jump the gym's plates allow, for example 0.5 or 2.5
     * @return a multiple of {@code stepKg} whose estimate is greater than the target
     * @throws IllegalArgumentException if a value is out of range
     */
    public static BigDecimal weightToBeat(BigDecimal targetE1rmKg, int reps, BigDecimal stepKg) {
        Objects.requireNonNull(targetE1rmKg, "targetE1rmKg");
        Objects.requireNonNull(stepKg, "stepKg");
        if (stepKg.signum() <= 0) {
            throw new IllegalArgumentException("stepKg must be positive");
        }
        if (targetE1rmKg.signum() < 0) {
            throw new IllegalArgumentException("targetE1rmKg must not be negative");
        }
        if (reps < MIN_REPS || reps > MAX_REPS) {
            throw new IllegalArgumentException("reps must be " + MIN_REPS + "-" + MAX_REPS);
        }
        // Start from the exact inverse, then correct for rounding in either direction.
        BigDecimal factor = BigDecimal.ONE.add(BigDecimal.valueOf(reps).divide(THIRTY, 4, RoundingMode.HALF_UP));
        BigDecimal steps = targetE1rmKg.divide(factor, 6, RoundingMode.HALF_UP)
                .divide(stepKg, 0, RoundingMode.CEILING).max(BigDecimal.ONE);
        while (estimateOneRepMax(stepKg.multiply(steps), reps).compareTo(targetE1rmKg) <= 0) {
            steps = steps.add(BigDecimal.ONE);
        }
        while (steps.compareTo(BigDecimal.ONE) > 0
                && estimateOneRepMax(stepKg.multiply(steps.subtract(BigDecimal.ONE)), reps).compareTo(targetE1rmKg) > 0) {
            steps = steps.subtract(BigDecimal.ONE);
        }
        return stepKg.multiply(steps).stripTrailingZeros().setScale(Math.max(2, stepKg.scale()), RoundingMode.UNNECESSARY);
    }
}
