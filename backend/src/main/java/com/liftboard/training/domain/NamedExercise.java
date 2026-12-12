package com.liftboard.training.domain;

import java.util.List;
import java.util.UUID;

/**
 * An exercise with its name and sets, as a routine, a draft or a workout shows it.
 *
 * @param exerciseId which exercise; {@code null} in a past workout once the exercise was deleted
 * @param name the exercise's name; a workout keeps the name it had when it was saved
 * @param sets the sets, in order
 */
public record NamedExercise(UUID exerciseId, String name, List<SetEntry> sets) {

    /**
     * Creates the entry with an unmodifiable copy of the sets.
     *
     * @param exerciseId which exercise, or {@code null}
     * @param name the name
     * @param sets the sets
     */
    public NamedExercise {
        sets = List.copyOf(sets);
    }
}
