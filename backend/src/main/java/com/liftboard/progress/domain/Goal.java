package com.liftboard.progress.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * How far a lifter is toward an achievement, for the "7 of 10" on the achievements page.
 *
 * @param current where they are now
 * @param target what the achievement needs
 * @param unit what the numbers count
 */
public record Goal(BigDecimal current, BigDecimal target, Unit unit) {

    /** What a goal's numbers count. */
    public enum Unit {
        /** Lifts, weeks, friends and so on. */
        COUNT,
        /** Kilograms; the app shows them in the lifter's unit. */
        KG,
        /** Something that either happened or did not: 0 or 1. */
        DONE
    }

    /** Checks the values. */
    public Goal {
        Objects.requireNonNull(current, "current");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(unit, "unit");
    }

    /**
     * A count goal.
     *
     * @param current how many so far
     * @param target how many are needed
     * @return the goal
     */
    public static Goal count(long current, long target) {
        return new Goal(BigDecimal.valueOf(current), BigDecimal.valueOf(target), Unit.COUNT);
    }

    /**
     * A weight goal.
     *
     * @param currentKg the heaviest so far
     * @param targetKg the weight needed
     * @return the goal
     */
    public static Goal kg(BigDecimal currentKg, BigDecimal targetKg) {
        return new Goal(currentKg, targetKg, Unit.KG);
    }

    /**
     * A yes-or-no goal.
     *
     * @param done whether it happened
     * @return the goal
     */
    public static Goal done(boolean done) {
        return new Goal(done ? BigDecimal.ONE : BigDecimal.ZERO, BigDecimal.ONE, Unit.DONE);
    }

    /** @return {@code true} once the target is reached */
    public boolean reached() {
        return current.compareTo(target) >= 0;
    }
}
