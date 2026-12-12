package com.liftboard.training.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * One set: a weight and a number of reps. In a routine it is the plan; in a workout it is what was
 * lifted, where zero reps means the set was skipped.
 *
 * @param weightKg the weight in kilograms; zero for a body-weight exercise
 * @param reps the reps
 */
public record SetEntry(BigDecimal weightKg, int reps) {

    /**
     * Creates a set.
     *
     * @param weightKg the weight in kilograms, not {@code null}
     * @param reps the reps
     */
    public SetEntry {
        Objects.requireNonNull(weightKg, "weightKg");
    }
}
