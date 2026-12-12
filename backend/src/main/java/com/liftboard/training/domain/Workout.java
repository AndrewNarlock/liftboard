package com.liftboard.training.domain;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * A finished workout on a calendar day.
 *
 * @param id the workout
 * @param routineId the routine it was saved from, or {@code null} once that routine was deleted
 * @param name the routine's name when it was saved
 * @param performedOn the lifter's calendar day
 * @param exercises what was lifted, in order
 */
public record Workout(UUID id, UUID routineId, String name, LocalDate performedOn, List<NamedExercise> exercises) {

    /**
     * Creates the workout with an unmodifiable copy of the exercises.
     *
     * @param id the workout
     * @param routineId its routine, or {@code null}
     * @param name its name
     * @param performedOn its day
     * @param exercises its exercises
     */
    public Workout {
        exercises = List.copyOf(exercises);
    }
}
