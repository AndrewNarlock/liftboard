package com.liftboard.training.domain;

import java.util.List;
import java.util.UUID;

/**
 * An exercise and its sets as the user sent them, before the exercise is looked up.
 *
 * @param exerciseId which exercise: a built-in one or one of the user's own
 * @param sets the sets, in order
 */
public record PlannedExercise(UUID exerciseId, List<SetEntry> sets) {

    /**
     * Creates the entry with an unmodifiable copy of the sets.
     *
     * @param exerciseId which exercise
     * @param sets the sets; {@code null} counts as none
     */
    public PlannedExercise {
        sets = sets == null ? List.of() : List.copyOf(sets);
    }
}
