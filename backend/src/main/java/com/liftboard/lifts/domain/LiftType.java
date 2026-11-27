package com.liftboard.lifts.domain;

import java.math.BigDecimal;

/**
 * The lifts LiftBoard ranks (docs/PLAN.md section 5.3). Each has a ceiling a little above the
 * raw world record, so typos such as 1000 kg are refused while every real lift fits.
 */
public enum LiftType {
    /** Back squat. */
    SQUAT(new BigDecimal("600")),
    /** Bench press. */
    BENCH(new BigDecimal("450")),
    /** Deadlift. */
    DEADLIFT(new BigDecimal("600")),
    /** Standing overhead press. */
    OHP(new BigDecimal("300"));

    private final BigDecimal maxWeightKg;

    LiftType(BigDecimal maxWeightKg) {
        this.maxWeightKg = maxWeightKg;
    }

    /**
     * Returns the heaviest weight accepted for this lift.
     *
     * @return kilograms
     */
    public BigDecimal maxWeightKg() {
        return maxWeightKg;
    }
}
