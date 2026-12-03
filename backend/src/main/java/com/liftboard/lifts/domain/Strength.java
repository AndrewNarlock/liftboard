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
}
