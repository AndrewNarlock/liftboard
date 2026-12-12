package com.liftboard.training.domain;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * A routine: a named template of exercises with planned sets.
 *
 * @param id the routine
 * @param name its name
 * @param exercises its exercises, in order
 * @param updatedAt when it last changed
 */
public record Routine(UUID id, String name, List<NamedExercise> exercises, Instant updatedAt) {

    /**
     * Creates the routine with an unmodifiable copy of the exercises.
     *
     * @param id the routine
     * @param name its name
     * @param exercises its exercises
     * @param updatedAt when it last changed
     */
    public Routine {
        exercises = List.copyOf(exercises);
    }
}
